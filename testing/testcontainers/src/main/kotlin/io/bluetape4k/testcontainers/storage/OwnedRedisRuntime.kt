package io.bluetape4k.testcontainers.storage

import io.bluetape4k.logging.KLogging
import io.bluetape4k.logging.debug
import io.bluetape4k.logging.warn
import io.bluetape4k.support.requireNotBlank
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/** 명시적으로 시작·종료할 Redis endpoint의 불변 연결 정보입니다. */
data class RedisEndpoint(
    val host: String,
    val port: Int,
    val url: String,
) {

    companion object {
        private const val MIN_PORT = 1
        private const val MAX_PORT = 65_535
    }

    init {
        host.requireNotBlank("host")
        require(port in MIN_PORT..MAX_PORT) { "port must be between $MIN_PORT and $MAX_PORT" }
        url.requireNotBlank("url")
    }

    /** 기존 `testcontainers.{namespace}.host/port/url` property bridge와 호환되는 값입니다. */
    fun properties(namespace: String = RedisServer.NAME): Map<String, String> {
        namespace.requireNotBlank("namespace")
        return linkedMapOf(
            "testcontainers.$namespace.host" to host,
            "testcontainers.$namespace.port" to port.toString(),
            "testcontainers.$namespace.url" to url,
        )
    }
}

/** Testcontainers 또는 다른 Redis 실행기를 감싸는 최소 lifecycle SPI입니다. */
interface RedisContainerHandle {

    /** 실행기를 시작합니다. */
    fun start()

    /** 실행기와 그 하위 자원을 종료합니다. */
    fun stop()

    /** 시작된 실행기의 연결 endpoint를 반환합니다. */
    fun endpoint(): RedisEndpoint
}

/** Redis 실행기의 명시적 소유권과 종료 상태를 정의하는 계약입니다. */
interface RedisRuntime: AutoCloseable {

    /** 실행기를 시작하고 연결 endpoint를 반환합니다. 이미 시작된 경우 같은 endpoint를 반환합니다. */
    fun start(): RedisEndpoint

    /** 실행기가 시작되어 종료 중이 아닌 상태인지 나타냅니다. */
    val isRunning: Boolean

    /** 실행기가 더 이상 시작될 수 없는 종료 상태인지 나타냅니다. */
    val isClosed: Boolean
}

/**
 * Redis handle의 시작·종료 소유권을 호출자에게 명시적으로 부여합니다.
 *
 * 생성자는 실행하지 않으며, `start()` 중 실패하면 이미 생성·시작된 handle을 즉시
 * 정리합니다. `close()`는 `stop()`이 성공한 뒤에만 `CLOSED`로 전이하고 handle을
 * 해제합니다. `stop()`이 실패하면 `STARTED`와 handle을 보존하므로 같은 handle로
 * 종료를 재시도할 수 있으며, 동시에 호출된 `close()`는 진행 중인 종료를 기다립니다.
 * 종료 실패의 원래 예외는 그대로 전달하고, `InterruptedException`이 발생하면 현재
 * 스레드의 interrupt 상태를 복원합니다. `start()` rollback에서 발생한 2차 종료
 * 실패는 기존 시작 실패 예외의 suppressed exception으로 유지됩니다.
 */
class OwnedRedisRuntime(
    private val factory: () -> RedisContainerHandle,
): RedisRuntime {

    companion object: KLogging()

    private enum class State { NEW, STARTED, CLOSING, CLOSED }

    private val lock = ReentrantLock()
    private val closeCompleted = lock.newCondition()
    private var state: State = State.NEW
    private var activeHandle: RedisContainerHandle? = null
    private var activeEndpoint: RedisEndpoint? = null

    override val isRunning: Boolean
        get() = lock.withLock { state == State.STARTED }

    override val isClosed: Boolean
        get() = lock.withLock { state == State.CLOSED }

    @Suppress("TooGenericExceptionCaught")
    override fun start(): RedisEndpoint = lock.withLock {
        awaitCloseCompletion()
        when (state) {
            State.STARTED -> return@withLock requireNotNull(activeEndpoint)
            State.CLOSED -> error("Redis runtime is already closed")
            State.NEW -> Unit
            State.CLOSING -> error("Redis runtime is closing")
        }

        log.debug { "Starting owned Redis runtime" }
        val handle = try {
            factory()
        } catch (failure: Throwable) {
            state = State.CLOSED
            log.warn(failure) { "Redis runtime factory failed" }
            throw failure
        }

        try {
            handle.start()
            val endpoint = handle.endpoint()
            activeHandle = handle
            activeEndpoint = endpoint
            state = State.STARTED
            log.debug { "Owned Redis runtime started" }
            endpoint
        } catch (failure: Throwable) {
            state = State.CLOSED
            rollback(handle, failure)
            throw failure
        }
    }

    /** 현재 endpoint를 시스템 프로퍼티로 등록하고 이전 값을 복원하는 handle을 반환합니다. */
    fun registerSystemProperties(namespace: String = RedisServer.NAME): AutoCloseable {
        val properties = start().properties(namespace)
        val previous = properties.mapValues { (key, _) -> System.getProperty(key) }
        properties.forEach { (key, value) -> System.setProperty(key, value) }

        return AutoCloseable {
            previous.forEach { (key, value) ->
                if (value == null) System.clearProperty(key) else System.setProperty(key, value)
            }
        }
    }

    @Suppress("TooGenericExceptionCaught")
    override fun close() {
        val handle = lock.withLock {
            awaitCloseCompletion()
            when (state) {
                State.NEW -> {
                    state = State.CLOSED
                    null
                }

                State.STARTED -> {
                    state = State.CLOSING
                    requireNotNull(activeHandle)
                }

                State.CLOSING -> error("Redis runtime close is already in progress")
                State.CLOSED -> null
            }
        } ?: return

        log.debug { "Closing owned Redis runtime" }
        try {
            handle.stop()
        } catch (interrupted: InterruptedException) {
            restoreStartedAfterCloseFailure()
            Thread.currentThread().interrupt()
            throw interrupted
        } catch (failure: Throwable) {
            restoreStartedAfterCloseFailure()
            log.warn(failure) { "Owned Redis runtime close failed; retaining handle for retry" }
            throw failure
        }

        lock.withLock {
            state = State.CLOSED
            activeHandle = null
            activeEndpoint = null
            closeCompleted.signalAll()
        }
    }

    private fun awaitCloseCompletion() {
        while (state == State.CLOSING) {
            try {
                closeCompleted.await()
            } catch (interrupted: InterruptedException) {
                Thread.currentThread().interrupt()
                throw interrupted
            }
        }
    }

    private fun restoreStartedAfterCloseFailure() {
        lock.withLock {
            state = State.STARTED
            closeCompleted.signalAll()
        }
    }

    @Suppress("TooGenericExceptionCaught")
    private fun rollback(handle: RedisContainerHandle, failure: Throwable) {
        try {
            handle.stop()
        } catch (interrupted: InterruptedException) {
            Thread.currentThread().interrupt()
            failure.addSuppressed(interrupted)
        } catch (rollbackFailure: Throwable) {
            log.warn(rollbackFailure) { "Redis runtime rollback failed" }
            failure.addSuppressed(rollbackFailure)
        }
    }
}
