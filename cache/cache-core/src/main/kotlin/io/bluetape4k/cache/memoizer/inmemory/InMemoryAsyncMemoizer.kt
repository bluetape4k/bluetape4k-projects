package io.bluetape4k.cache.memoizer.inmemory

import io.bluetape4k.cache.memoizer.AsyncMemoizer
import io.bluetape4k.cache.memoizer.SingleFlight
import io.bluetape4k.logging.coroutines.KLoggingChannel
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap

/**
 * 이 [CompletableFuture] 기반 evaluator에 대한 [InMemoryAsyncMemoizer]를 생성합니다.
 *
 * ```kotlin
 * val memo = ({ key: String -> CompletableFuture.completedFuture(key.length) }).asyncMemoizer()
 * val result = memo("hello").join()
 * // result == 5
 * val result2 = memo("hello").join()  // returned immediately from the cache
 * // result2 == 5
 * ```
 */
fun <T: Any, R: Any> ((T) -> CompletableFuture<R>).asyncMemoizer(): InMemoryAsyncMemoizer<T, R> =
    InMemoryAsyncMemoizer(this)

/**
 * 같은 키의 계산을 공유하고 성공한 결과를 메모리에 저장한다.
 *
 * 호출마다 독립된 [CompletableFuture]를 반환한다. 반환된 Future를 취소해도 원본 계산과
 * 다른 호출자는 영향을 받지 않는다. 원본 계산이 실패하거나 취소되면 대기자에게 원인을
 * 전달하고 다음 요청에서 재시도한다. Java에서 전달한 null 결과는 [NullPointerException]으로 실패한다.
 *
 * [clear] 이전에 등록된 계산은 기존 호출자에게 결과를 전달하지만 캐시에 다시 저장하지 않는다.
 */
class InMemoryAsyncMemoizer<in T: Any, R: Any>(
    private val evaluator: (T) -> CompletableFuture<R>,
): AsyncMemoizer<T, R> {

    companion object: KLoggingChannel()

    private val resultCache = ConcurrentHashMap<@UnsafeVariance T, R>()
    private val singleFlight = SingleFlight<@UnsafeVariance T, R>()

    override fun invoke(input: T): CompletableFuture<R> {
        resultCache[input]?.let { return CompletableFuture.completedFuture(it) }

        return singleFlight.runAsync(input) { token ->
            resultCache[input]?.let { return@runAsync CompletableFuture.completedFuture(it) }
            evaluator(input).thenApply { result ->
                if (result == null) {
                    throw NullPointerException("evaluator returned null for input $input")
                }
                singleFlight.publish(token) {
                    resultCache[input] = result
                }
                result
            }
        }
    }

    override fun clear() {
        singleFlight.clear { resultCache.clear() }
    }
}
