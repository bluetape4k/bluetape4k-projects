package io.bluetape4k.cache.memoizer.jcache

import io.bluetape4k.cache.memoizer.AsyncMemoizer
import io.bluetape4k.cache.memoizer.AsyncMemoizerState
import io.bluetape4k.logging.coroutines.KLoggingChannel
import java.util.concurrent.CompletableFuture

/**
 * JCache를 이용하는 [JCacheAsyncMemoizer]를 생성합니다.
 *
 * ```kotlin
 * val cachingProvider = Caching.getCachingProvider()
 * val cacheManager = cachingProvider.cacheManager
 * val cache = cacheManager.getCache<String, Int>("myCache")
 * val memo = cache.asyncMemoizer { key -> CompletableFuture.completedFuture(key.length) }
 * val result = memo("hello").join()
 * // result == 5
 * ```
 */
fun <T: Any, R: Any> javax.cache.Cache<T, R>.asyncMemoizer(
    evaluator: (T) -> CompletableFuture<R>,
): JCacheAsyncMemoizer<T, R> =
    JCacheAsyncMemoizer(this, evaluator)

/**
 * Memoizes an async function using a JCache so repeated calls return the cached result.
 *
 * ```kotlin
 * val cachingProvider = Caching.getCachingProvider()
 * val cacheManager = cachingProvider.cacheManager
 * val cache = cacheManager.getCache<String, Int>("myCache")
 * val memo = JCacheAsyncMemoizer(cache) { key -> CompletableFuture.completedFuture(key.length) }
 * val result = memo("hello").join()
 * // result == 5
 * ```
 *
 * [clear] 이전 계산은 기존 호출자에게만 전달하며, 새 계산을 덮어쓰지 않습니다.
 * 캐시에 저장하지 못하면 대기 중인 Future를 원인 예외로 완료합니다.
 */
class JCacheAsyncMemoizer<in T: Any, R: Any>(
    private val jcache: javax.cache.Cache<@UnsafeVariance T, R>,
    private val evaluator: (T) -> CompletableFuture<R>,
): AsyncMemoizer<T, R> {

    companion object: KLoggingChannel()

    private val state = AsyncMemoizerState(
        read = jcache::get,
        write = jcache::put,
        invalidate = jcache::clear,
        evaluate = evaluator,
    )

    override fun invoke(input: T): CompletableFuture<R> = state.get(input)

    override fun clear() = state.clear()
}
