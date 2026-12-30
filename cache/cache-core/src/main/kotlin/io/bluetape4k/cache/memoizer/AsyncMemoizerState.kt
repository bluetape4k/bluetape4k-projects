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
            val existing = pending[key] ?: read(key)?.let { CompletableFuture.completedFuture(it) }
            if (existing != null) return existing
            CompletableFuture<V>().also { pending[key] = it }
        }

        runCatching {
            evaluate(key).whenComplete { value, error -> finish(key, promise, value, error) }
        }.onFailure { finish(key, promise, null, it) }
        return promise
    }

    private fun finish(key: K, promise: CompletableFuture<V>, value: V?, error: Throwable?) {
        // 저장 실패도 원래 호출자가 받은 Future로 전달해야 한다.
        val publication = runCatching {
            lock.withLock {
                val current = pending.remove(key, promise)
                if (current && error == null && value != null) write(key, value)
            }
            error?.let { throw it }
            value ?: throw nullFailure(key)
        }
        publication.fold(promise::complete, promise::completeExceptionally)
    }

    fun clear() = lock.withLock {
        pending.clear()
        invalidate()
    }
}
