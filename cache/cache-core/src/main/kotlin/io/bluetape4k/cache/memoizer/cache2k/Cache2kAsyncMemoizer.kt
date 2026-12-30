package io.bluetape4k.cache.memoizer.cache2k

import io.bluetape4k.cache.memoizer.AsyncMemoizer
import io.bluetape4k.cache.memoizer.AsyncMemoizerState
import io.bluetape4k.exceptions.BluetapeException
import io.bluetape4k.logging.coroutines.KLoggingChannel
import org.cache2k.Cache
import java.util.concurrent.CompletableFuture

/**
 * Cache2k Cache를 이용하여 [AsyncMemoizer]를 생성합니다.
 *
 * ```kotlin
 * val cache = cache2k<String, Int> { entryCapacity = 1000 }.build()
 * val memo = cache.asyncMemoizer { key -> CompletableFuture.completedFuture(key.length) }
 * val result = memo("hello").join()
 * // result == 5
 * ```
 */
fun <T: Any, R: Any> Cache<T, R>.asyncMemoizer(
    asyncEvaluator: (T) -> CompletableFuture<R>,
): AsyncMemoizer<T, R> =
    Cache2kAsyncMemoizer(this, asyncEvaluator)

/**
 * Cache2k Cache를 이용하여 [AsyncMemoizer]를 생성합니다.
 *
 * ```kotlin
 * val cache = cache2k<String, Int> { entryCapacity = 1000 }.build()
 * val memo = ({ key: String -> CompletableFuture.completedFuture(key.length) }).withMemoizer(cache)
 * val result = memo("hello").join()
 * // result == 5
 * ```
 */
fun <T: Any, R: Any> ((T) -> CompletableFuture<R>).withMemoizer(cache: Cache<T, R>): AsyncMemoizer<T, R> =
    Cache2kAsyncMemoizer(cache, this)

/**
 * Cache2k Cache를 이용하여 메소드의 실행 결과를 캐시하여, 재 실행 시에 빠르게 응답할 수 있도록 합니다.
 *
 * [clear] 이전 계산은 기존 호출자에게만 전달하며, 새 계산을 덮어쓰지 않습니다.
 * 캐시에 저장하지 못하면 대기 중인 Future를 원인 예외로 완료합니다.
 */
class Cache2kAsyncMemoizer<T: Any, R: Any>(
    private val cache: Cache<T, R>,
    private val asyncEvaluator: (T) -> CompletableFuture<R>,
): AsyncMemoizer<T, R> {

    companion object: KLoggingChannel()

    private val state = AsyncMemoizerState(
        read = cache::peek,
        write = cache::put,
        invalidate = cache::clear,
        evaluate = asyncEvaluator,
        nullFailure = { BluetapeException("asyncEvaluator returns null. input=$it") },
    )

    override fun invoke(input: T): CompletableFuture<R> = state.get(input)

    override fun clear() = state.clear()
}
