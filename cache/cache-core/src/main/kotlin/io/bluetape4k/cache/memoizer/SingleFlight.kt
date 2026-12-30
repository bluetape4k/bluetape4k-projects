package io.bluetape4k.cache.memoizer

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * 같은 키의 동시 호출은 첫 호출의 계산을 공유한다.
 * 등록과 결과 반영만 [clear]와 직렬화하고, 평가 및 대기는 잠금 밖에서 수행한다.
 * 이전 세대의 호출자는 결과를 받지만 새 세대의 캐시를 변경할 수 없다.
 */
internal class SingleFlight<K: Any, V: Any> {

    private val lock = ReentrantLock()
    private var generation = SingleFlightToken()
    private val blockingFlights = ConcurrentHashMap<K, BlockingFlight<V>>()
    private val asyncFlights = ConcurrentHashMap<K, CompletableFuture<V>>()
    private val suspendFlights = ConcurrentHashMap<K, CompletableDeferred<V>>()

    fun isCurrent(token: SingleFlightToken): Boolean = lock.withLock { generation === token }

    fun publish(token: SingleFlightToken, write: () -> Unit) {
        lock.withLock {
            if (generation === token) write()
        }
    }

    fun clear(clearCache: () -> Unit = {}) {
        lock.withLock {
            generation = SingleFlightToken()
            blockingFlights.clear()
            asyncFlights.clear()
            suspendFlights.clear()
            clearCache()
        }
    }

    fun run(key: K, evaluator: (SingleFlightToken) -> V): V {
        val flight = BlockingFlight<V>()
        val token: SingleFlightToken
        val existing = lock.withLock {
            token = generation
            blockingFlights.putIfAbsent(key, flight)
        }
        if (existing != null) return existing.await()

        try {
            val result = evaluator(token)
            flight.complete(result)
            return result
        } catch (e: Throwable) {
            flight.completeExceptionally(e)
            throw e
        } finally {
            blockingFlights.remove(key, flight)
        }
    }

    fun runAsync(key: K, evaluator: (SingleFlightToken) -> CompletableFuture<V>): CompletableFuture<V> {
        val promise = CompletableFuture<V>()
        val token: SingleFlightToken
        val existing = lock.withLock {
            token = generation
            asyncFlights.putIfAbsent(key, promise)
        }
        if (existing != null) return existing.copy()

        try {
            evaluator(token).whenComplete { result, error ->
                asyncFlights.remove(key, promise)
                when {
                    error != null -> promise.completeExceptionally(error)
                    result == null -> promise.completeExceptionally(
                        NullPointerException("evaluator returned null for input $key")
                    )
                    else          -> promise.complete(result)
                }
            }
        } catch (e: Throwable) {
            asyncFlights.remove(key, promise)
            promise.completeExceptionally(e)
        }

        // 최초 호출자도 내부 계산을 직접 취소하거나 완료할 수 없도록 분리한다.
        return promise.copy()
    }

    suspend fun runSuspend(key: K, evaluator: suspend (SingleFlightToken) -> V): V {
        val deferred = CompletableDeferred<V>()
        val token: SingleFlightToken
        val existing = lock.withLock {
            token = generation
            suspendFlights.putIfAbsent(key, deferred)
        }
        if (existing != null) return existing.await()

        try {
            val result = evaluator(token)
            deferred.complete(result)
            return result
        } catch (e: CancellationException) {
            deferred.completeExceptionally(e)
            throw e
        } catch (e: Throwable) {
            deferred.completeExceptionally(e)
            throw e
        } finally {
            suspendFlights.remove(key, deferred)
        }
    }

    private class BlockingFlight<V: Any> {

        private val latch = CountDownLatch(1)

        @Volatile
        private var result: V? = null

        @Volatile
        private var error: Throwable? = null

        fun complete(value: V) {
            result = value
            latch.countDown()
        }

        fun completeExceptionally(cause: Throwable) {
            error = cause
            latch.countDown()
        }

        fun await(): V {
            try {
                latch.await()
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                throw e
            }

            error?.let { throw it }
            @Suppress("UNCHECKED_CAST")
            return result as V
        }
    }
}

internal class SingleFlightToken
