package io.bluetape4k.cache.memoizer

import java.util.concurrent.CompletableFuture
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * 같은 키의 계산을 공유하고, 캐시 쓰기와 [clear]의 순서를 보장한다.
 * 평가 함수와 Future 완료 콜백은 다른 키를 요청할 수 있으므로 잠금 밖에서 실행한다.
 */
internal class AsyncMemoizerState<K: Any, V: Any>(
    private val read: (K) -> V?,
    private val write: (K, V) -> Unit,
    private val invalidate: () -> Unit,
    private val evaluate: (K) -> CompletableFuture<V>,
    private val nullFailure: (K) -> Throwable = { NullPointerException("evaluator returned null for input $it") },
) {
    private val lock = ReentrantLock()
    private val pending = HashMap<K, CompletableFuture<V>>()

    fun get(key: K): CompletableFuture<V> {
        val promise = lock.withLock {
            pending[key]?.let { return it }
            read(key)?.let { return CompletableFuture.completedFuture(it) }
            CompletableFuture<V>().also { pending[key] = it }
        }

        fun fail(error: Throwable) {
            lock.withLock { pending.remove(key, promise) }
            promise.completeExceptionally(error)
        }

        runCatching {
            evaluate(key).whenComplete { value, error ->
                when {
                    error != null -> fail(error)
                    value == null -> fail(nullFailure(key))
                    else -> {
                        val stored = runCatching {
                            lock.withLock {
                                // clear로 등록이 사라졌거나 교체됐다면 기존 호출자에게만 결과를 준다.
                                if (pending.remove(key, promise)) write(key, value)
                            }
                        }
                        stored.fold({ promise.complete(value) }, promise::completeExceptionally)
                    }
                }
            }
        }.onFailure(::fail)
        return promise
    }

    fun clear() = lock.withLock {
        pending.clear()
        invalidate()
    }
}
