package io.bluetape4k.cache.memoizer.ehcache

import io.bluetape4k.cache.memoizer.AsyncMemoizer
import io.bluetape4k.cache.memoizer.AsyncMemoizerState
import io.bluetape4k.logging.coroutines.KLoggingChannel
import org.ehcache.Cache
import java.util.concurrent.CompletableFuture

/**
 * Ehcache를 이용하는 [EhCacheAsyncMemoizer]를 생성합니다.
 *
 * ```kotlin
 * val cacheManager = CacheManagerBuilder.newCacheManagerBuilder().build(true)
 * val cache = cacheManager.createCache(
 *     "myCache",
 *     CacheConfigurationBuilder.newCacheConfigurationBuilder(
 *         String::class.java, Int::class.javaObjectType,
 *         ResourcePoolsBuilder.heap(1000)
 *     )
 * )
 * val memo = cache.asyncMemoizer { key -> CompletableFuture.completedFuture(key.length) }
 * val result = memo("hello").join()
 * // result == 5
 * ```
 */
fun <T: Any, R: Any> Cache<T, R>.asyncMemoizer(
    evaluator: (T) -> CompletableFuture<R>,
): EhCacheAsyncMemoizer<T, R> = EhCacheAsyncMemoizer(this, evaluator)

/**
 * 비동기 함수를 Ehcache 기반 [EhCacheAsyncMemoizer]로 감쌉니다.
 *
 * ```kotlin
 * val cacheManager = CacheManagerBuilder.newCacheManagerBuilder().build(true)
 * val cache = cacheManager.createCache(
 *     "myCache",
 *     CacheConfigurationBuilder.newCacheConfigurationBuilder(
 *         String::class.java, Int::class.javaObjectType,
 *         ResourcePoolsBuilder.heap(1000)
 *     )
 * )
 * val memo = ({ key: String -> CompletableFuture.completedFuture(key.length) }).withAsyncMemoizer(cache)
 * val result = memo("hello").join()
 * // result == 5
 * ```
 */
fun <T: Any, R: Any> ((T) -> CompletableFuture<R>).withAsyncMemoizer(
    cache: Cache<T, R>,
): EhCacheAsyncMemoizer<T, R> = EhCacheAsyncMemoizer(cache, this)

/**
 * Memoizes an async function using an EhCache [Cache] so repeated calls return the cached result.
 *
 * ```kotlin
 * val cacheManager = CacheManagerBuilder.newCacheManagerBuilder().build(true)
 * val cache = cacheManager.createCache(
 *     "myCache",
 *     CacheConfigurationBuilder.newCacheConfigurationBuilder(
 *         String::class.java, Int::class.javaObjectType,
 *         ResourcePoolsBuilder.heap(1000)
 *     )
 * )
 * val memo = EhCacheAsyncMemoizer(cache) { key -> CompletableFuture.completedFuture(key.length) }
 * val result = memo("hello").join()
 * // result == 5
 * ```
 *
 * [clear] 이전 계산은 기존 호출자에게만 전달하며, 새 계산을 덮어쓰지 않습니다.
 * 캐시에 저장하지 못하면 대기 중인 Future를 원인 예외로 완료합니다.
 */
class EhCacheAsyncMemoizer<T: Any, R: Any>(
    private val cache: Cache<T, R>,
    private val evaluator: (T) -> CompletableFuture<R>,
): AsyncMemoizer<T, R> {
    companion object: KLoggingChannel()

    private val state = AsyncMemoizerState(
        read = cache::get,
        write = cache::put,
        invalidate = cache::clear,
        evaluate = evaluator,
        nullFailure = { NullPointerException("evaluator returned null for key $it") },
    )

    override fun invoke(key: T): CompletableFuture<R> = state.get(key)

    override fun clear() = state.clear()
}
