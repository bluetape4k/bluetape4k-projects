package io.bluetape4k.cache.memoizer

import com.hazelcast.map.IMap
import io.bluetape4k.logging.KLogging
import io.bluetape4k.logging.debug
import okio.withLock
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.locks.ReentrantLock

/**
 * [IMap]을 사용하는 비동기 메모이저 확장 함수입니다.
 *
 * ```kotlin
 * val imap: IMap<Int, Int> = hazelcastClient.getMap("squares")
 * val memoizer = imap.asyncMemoizer { key -> key * key }
 * val result = memoizer(5).get()  // 25
 * ```
 *
 * @param evaluator 수행할 함수
 * @return [AsyncHazelcastMemoizer] 인스턴스
 */
fun <K: Any, V: Any> IMap<K, V>.asyncMemoizer(evaluator: (K) -> V): AsyncHazelcastMemoizer<K, V> =
    AsyncHazelcastMemoizer(this, evaluator)

/**
 * [IMap]을 사용하는 비동기 메모이저 확장 함수입니다.
 *
 * ```kotlin
 * val memoizer = { key: Int -> key * key }.asyncMemoizer(imap)
 * val result = memoizer(5).get()
 * ```
 *
 * @receiver 실행할 함수
 * @param imap Hazelcast [IMap] 인스턴스
 * @return [AsyncHazelcastMemoizer] 인스턴스
 */
fun <K: Any, V: Any> ((K) -> V).asyncMemoizer(imap: IMap<K, V>): AsyncHazelcastMemoizer<K, V> =
    AsyncHazelcastMemoizer(imap, this)

/**
 * [evaluator] 결과를 Hazelcast [IMap]에 저장하는 비동기 메모이저입니다.
 * `IMap.getAsync()`로 캐시를 조회하고, 없으면 [evaluator]를 실행 후 저장합니다.
 * 같은 JVM에서 동일 키가 동시에 요청되면 in-flight 연산을 공유하여 중복 실행을 줄입니다.
 *
 * ```kotlin
 * val imap: IMap<Int, Int> = hazelcastClient.getMap("squares")
 * val memoizer = AsyncHazelcastMemoizer(imap) { key -> key * key }
 * val result = memoizer(5).get()  // 25
 * ```
 *
 * @property imap      Hazelcast [IMap] 인스턴스
 * @property evaluator 실행할 함수
 */
class AsyncHazelcastMemoizer<K: Any, V: Any>(
    val imap: IMap<K, V>,
    val evaluator: (K) -> V,
): AsyncMemoizer<K, V> {

    companion object: KLogging()

    private val inFlight = ConcurrentHashMap<K, CompletableFuture<V>>()
    private val lock = ReentrantLock()

    override fun invoke(key: K): CompletableFuture<V> {
        // 1. in-flight 확인 또는 신규 등록 (Virtual Thread-safe)
        val promise = CompletableFuture<V>()
        val existing = lock.withLock { inFlight.putIfAbsent(key, promise) }
        if (existing != null) return existing

        // 2. Hazelcast에서 캐시 조회 후, miss 시 evaluator 실행
        imap.getAsync(key)
            .thenCompose { cached ->
                if (cached != null) {
                    CompletableFuture.completedFuture(cached)
                } else {
                    CompletableFuture.supplyAsync {
                        val value = evaluator(key)
                        lock.withLock {
                            if (inFlight[key] === promise) imap.putIfAbsent(key, value) ?: value
                            else value
                        }
                    }
                }
            }
            .whenComplete { result, error ->
                // remove(key, promise) 로 value-pair 제거: 동일 promise 만 제거해 race를 방지한다.
                // remove가 complete 보다 먼저 실행되어야 다음 호출이 새 in-flight를 등록할 수 있다.
                // remove(key) 만 사용하면 동시에 등록된 다른 promise가 지워지는 race가 발생한다.
                inFlight.remove(key, promise)
                if (error != null) promise.completeExceptionally(error)
                else promise.complete(result)
            }

        return promise
    }

    override fun clear() {
        log.debug { "모든 메모이제이션 값 삭제: map=${imap.name}" }
        lock.withLock {
            inFlight.clear()
            imap.clear()
        }
    }
}
