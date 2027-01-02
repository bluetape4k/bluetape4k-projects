package io.bluetape4k.concurrent.virtualthread

import io.bluetape4k.concurrent.asCompletableFuture
import io.bluetape4k.concurrent.completableFutureOf
import io.bluetape4k.concurrent.get
import io.bluetape4k.concurrent.sequence
import io.bluetape4k.concurrent.virtualthread.api.VirtualThreads
import io.bluetape4k.javatimes.requirePositiveDuration
import io.bluetape4k.utils.ShutdownQueue
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutorService
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * Virtual Thread를 사용하는 Executor의 Singleton 인스턴스
 */
@Suppress("JavaDefaultMethodsNotOverriddenByDelegation")
object VirtualThreadExecutor: ExecutorService by VirtualThreads.executorService() {
    init {
        // Thread memory leak 방지를 위해 ShutdownQueue에 등록
        ShutdownQueue.register(this)
    }
}


/**
 * Virtual thread 를 이용하여 비동기 작업을 수행합니다.
 *
 * ```kotlin
 * val vfuture: VirtualFuture<Int> = virtualFuture {
 *     Thread.sleep(500)
 *     42
 * }
 * val result = vfuture.await() // 42
 * ```
 *
 * @param executor 작업을 실행할 [ExecutorService] (기본값: [VirtualThreadExecutor])
 * @param callable 비동기로 수행할 작업
 * @return [VirtualFuture] 인스턴스
 */
@JvmName("virtualFutureForCallable")
inline fun <T> virtualFuture(
    executor: ExecutorService = VirtualThreadExecutor,
    crossinline callable: () -> T,
): VirtualFuture<T> {
    return VirtualFuture(executor.submit<T> { callable() })
}

/**
 * 여러 작업을 비동기로 수행하고 입력 순서대로 결과를 반환합니다.
 * 집계 결과를 취소하면 미완료 작업에 인터럽트를 동반한 취소를 요청합니다.
 * 제출 도중 실패하면 앞서 수락된 작업을 취소하고 원래 예외를 전파합니다. 실행기는 종료하지 않습니다.
 *
 * ```kotlin
 * val tasks = listOf(
 *     { Thread.sleep(100); 1 },
 *     { Thread.sleep(200); 2 },
 *     { Thread.sleep(300); 3 },
 * )
 * val future = virtualFutureAll(tasks)
 * val result = future.await() // [1, 2, 3]
 * ```
 *
 * @param T 작업 결과 타입
 * @param tasks 병렬로 실행할 작업 목록
 * @param executor 작업을 실행할 [ExecutorService] (기본값: [VirtualThreadExecutor])
 * @return 모든 작업의 결과를 담은 [VirtualFuture] 인스턴스
 */
fun <T> virtualFutureAll(
    tasks: Collection<() -> T>,
    executor: ExecutorService = VirtualThreadExecutor,
): VirtualFuture<List<T>> {
    if (tasks.isEmpty()) {
        return VirtualFuture(completableFutureOf(emptyList()))
    }
    val futures = submitAll(tasks, executor)
    val combined = futures.sequence(executor)

    return VirtualFuture(combined)
}

/**
 * 여러 작업을 virtual thread에서 비동기로 실행하고 입력 순서대로 결과를 반환합니다.
 * 모든 작업이 [timeout] 안에 완료되지 않으면 집계 future는 [java.util.concurrent.TimeoutException]으로 실패합니다.
 *
 * 제출 도중 실패하면 앞서 수락된 작업을 취소하고 원래 예외를 전파합니다. 실행기는 종료하지 않습니다.
 * 집계 결과를 직접 취소하거나 제한 시간이 초과되면 미완료 작업에 인터럽트를 동반한 취소를 요청합니다.
 * 취소는 협력적으로 처리되므로 interruption을 무시하는 작업 코드는 집계 future가 완료된 뒤에도 계속 실행될 수 있습니다.
 * 제한 시간이 초과된 결과를 기다리면 [java.util.concurrent.TimeoutException]을 원인으로 하는
 * [java.util.concurrent.ExecutionException]이 발생합니다.
 *
 * ```kotlin
 * val tasks = listOf(
 *     { Thread.sleep(100); 1 },
 *     { Thread.sleep(200); 2 },
 *     { Thread.sleep(300); 3 },
 * )
 * val future = virtualFutureAll(tasks, timeout = Duration.ofSeconds(5))
 * val result = future.await() // [1, 2, 3]
 * ```
 *
 * @param T 작업 결과 타입입니다.
 * @param tasks 병렬로 실행할 작업 목록입니다.
 * @param executor 작업 실행에 사용할 executor입니다. 기본값은 [VirtualThreadExecutor]입니다.
 * @param timeout 집계 작업에 허용되는 최대 시간입니다.
 * @return 모든 작업 결과를 입력 순서대로 담은 [VirtualFuture]입니다.
 */
fun <T> virtualFutureAll(
    tasks: Collection<() -> T>,
    executor: ExecutorService = VirtualThreadExecutor,
    timeout: java.time.Duration,
): VirtualFuture<List<T>> {
    if (tasks.isEmpty()) {
        return VirtualFuture(completableFutureOf(emptyList()))
    }
    val timeoutNanos = TimeUnit.NANOSECONDS.convert(timeout)
    val futures = submitAll(tasks, executor)
    val combined = futures.sequence(executor).orTimeout(timeoutNanos, TimeUnit.NANOSECONDS)

    // 파생 단계를 반환하면 sequence가 등록한 취소 전파 경로가 끊긴다.
    combined.whenComplete { _, error ->
        if (error is TimeoutException) {
            futures.forEach { it.cancel(true) }
        }
    }

    return VirtualFuture(combined)
}

private fun <T> submitAll(
    tasks: Collection<() -> T>,
    executor: ExecutorService,
): List<CompletableFuture<T>> {
    val accepted = ArrayList<Future<T>>(tasks.size)
    return runCatching {
        tasks.forEach { task -> accepted.add(executor.submit<T> { task() }) }
        accepted.map { it.asCompletableFuture() }
    }.onFailure { failure ->
        accepted.forEach { task ->
            runCatching { task.cancel(true) }.onFailure { cleanup ->
                if (cleanup !== failure) failure.addSuppressed(cleanup)
            }
        }
    }.getOrThrow()
}

/**
 * 모든 [VirtualFuture]의 작업이 완료될 때까지 대기하고, 결과를 [List]로 반환합니다.
 *
 * ```kotlin
 * val futures = listOf(
 *     virtualFuture { Thread.sleep(100); 1 },
 *     virtualFuture { Thread.sleep(200); 2 },
 *     virtualFuture { Thread.sleep(300); 3 },
 * )
 * val results = futures.awaitAll() // [1, 2, 3]
 * ```
 *
 * @return 모든 작업의 결과 목록 (입력 순서 유지)
 */
fun <T> Iterable<VirtualFuture<T>>.awaitAll(): List<T> {
    if (this is Collection && isEmpty()) {
        return emptyList()
    }
    return map { it.toCompletableFuture() }.sequence(VirtualThreadExecutor).get()
}

/**
 * 모든 [VirtualFuture]의 작업이 제한시간 [timeout] 동안 완료될 때까지 대기하고, 결과를 [List]로 반환합니다.
 * 제한 시간 내에 완료되지 않으면 [java.util.concurrent.TimeoutException]을 던집니다.
 * 이 함수는 대기만 제한하며, 호출자가 소유한 입력 [VirtualFuture]는 취소하지 않습니다.
 *
 * ```kotlin
 * val futures = listOf(
 *     virtualFuture { Thread.sleep(100); 1 },
 *     virtualFuture { Thread.sleep(200); 2 },
 * )
 * val results = futures.awaitAll(Duration.ofSeconds(2)) // [1, 2]
 * ```
 *
 * @param timeout 최대 대기 시간
 * @return 모든 작업의 결과 목록 (입력 순서 유지)
 * @throws java.util.concurrent.TimeoutException 제한 시간 초과 시
 */
fun <T> Iterable<VirtualFuture<T>>.awaitAll(timeout: java.time.Duration): List<T> {
    if (this is Collection && isEmpty()) {
        return emptyList()
    }

    return map { it.toCompletableFuture() }
        .sequence(VirtualThreadExecutor)
        .get(timeout)
}

/**
 * vararg 형태로 전달한 모든 [VirtualFuture]의 작업이 완료될 때까지 대기하고, 결과를 [List]로 반환합니다.
 *
 * ```kotlin
 * val f1 = virtualFuture { Thread.sleep(100); 1 }
 * val f2 = virtualFuture { Thread.sleep(200); 2 }
 * val f3 = virtualFuture { Thread.sleep(300); 3 }
 *
 * val results = awaitAll(f1, f2, f3) // [1, 2, 3]
 * ```
 *
 * @param vfutures 대기할 [VirtualFuture] 목록
 * @return 모든 작업의 결과 목록 (입력 순서 유지)
 */
fun <T> awaitAll(vararg vfutures: VirtualFuture<T>): List<T> {
    return vfutures.toList().awaitAll()
}

/**
 * vararg 형태로 전달한 모든 [VirtualFuture]의 작업이 제한시간 [timeout] 동안 완료될 때까지 대기하고, 결과를 [List]로 반환합니다.
 * 제한 시간 내에 완료되지 않으면 [java.util.concurrent.TimeoutException]을 던집니다.
 *
 * ```kotlin
 * val f1 = virtualFuture { Thread.sleep(100); 1 }
 * val f2 = virtualFuture { Thread.sleep(200); 2 }
 *
 * val results = awaitAll(Duration.ofSeconds(2), f1, f2) // [1, 2]
 * ```
 *
 * @param timeout 최대 대기 시간
 * @param vfutures 대기할 [VirtualFuture] 목록
 * @return 모든 작업의 결과 목록 (입력 순서 유지)
 * @throws java.util.concurrent.TimeoutException 제한 시간 초과 시
 */
fun <T> awaitAll(timeout: java.time.Duration, vararg vfutures: VirtualFuture<T>): List<T> {
    timeout.requirePositiveDuration("timeout")
    return vfutures.toList().awaitAll(timeout)
}
