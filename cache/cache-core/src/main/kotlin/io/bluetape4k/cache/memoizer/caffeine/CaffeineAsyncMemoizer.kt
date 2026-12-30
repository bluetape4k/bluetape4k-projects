package io.bluetape4k.cache.memoizer.caffeine

import com.github.benmanes.caffeine.cache.Cache
import io.bluetape4k.cache.memoizer.AsyncMemoizer
import io.bluetape4k.cache.memoizer.AsyncMemoizerState
import io.bluetape4k.logging.coroutines.KLoggingChannel
import java.util.concurrent.CompletableFuture

/**
 * 이 Caffeine [Cache]를 backend로 사용하는 [CaffeineAsyncMemoizer]를 생성합니다.
 *
 * ```kotlin
 * val cache = Caffeine.newBuilder().maximumSize(1000).build<String, Int>()
 * val memo = cache.asyncMemoizer { key -> CompletableFuture.completedFuture(key.length) }
 * val result = memo("hello").join()
 * // result == 5
 * ```
 *
 * @param T cache key type
 * @param R cache value type
 * @param evaluator function that produces the cache value asynchronously
 */
fun <T: Any, R: Any> Cache<T, R>.asyncMemoizer(
    evaluator: (T) -> CompletableFuture<R>,
): CaffeineAsyncMemoizer<T, R> = CaffeineAsyncMemoizer(this, evaluator)

/**
 * Wraps an async function with a Caffeine-backed [CaffeineAsyncMemoizer].
 *
 * ```kotlin
 * val cache = Caffeine.newBuilder().maximumSize(1000).build<String, Int>()
 * val memo = ({ key: String -> CompletableFuture.completedFuture(key.length) }).withAsyncMemoizer(cache)
 * val result = memo("hello").join()
 * // result == 5
 * ```
 */
fun <T: Any, R: Any> ((T) -> CompletableFuture<R>).withAsyncMemoizer(
    cache: Cache<T, R>,
): CaffeineAsyncMemoizer<T, R> = CaffeineAsyncMemoizer(cache, this)

/**
 * Memoizes an async function using a Caffeine [Cache] so repeated calls return the cached result.
 *
 * ```kotlin
 * val cache = Caffeine.newBuilder().maximumSize(1000).build<String, Int>()
 * val memo = CaffeineAsyncMemoizer(cache) { key -> CompletableFuture.completedFuture(key.length) }
 * val result = memo("hello").join()
 * // result == 5
 * ```
 *
 * [clear] 이전 계산은 기존 호출자에게만 전달하며, 새 계산을 덮어쓰지 않습니다.
 * 캐시에 저장하지 못하면 대기 중인 Future를 원인 예외로 완료합니다.
 */
class CaffeineAsyncMemoizer<T: Any, R: Any>(
    private val cache: Cache<T, R>,
    private val evaluator: (T) -> CompletableFuture<R>,
): AsyncMemoizer<T, R> {
    companion object: KLoggingChannel()

    private val state = AsyncMemoizerState(
        read = cache::getIfPresent,
        write = cache::put,
        invalidate = cache::invalidateAll,
        evaluate = evaluator,
    )

    override fun invoke(input: T): CompletableFuture<R> = state.get(input)

    override fun clear() = state.clear()
}
