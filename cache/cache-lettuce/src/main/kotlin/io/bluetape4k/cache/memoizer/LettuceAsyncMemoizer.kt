package io.bluetape4k.cache.memoizer

import io.bluetape4k.logging.KLogging
import io.bluetape4k.logging.debug
import io.bluetape4k.redis.lettuce.map.LettuceMap
import kotlin.concurrent.withLock
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.locks.ReentrantLock

/**
 * [LettuceMap]을 사용하는 비동기 메모이저 확장 함수입니다.
 *
 * ```kotlin
 * val connection = redisClient.connect(LettuceLongCodec)
 * val map = LettuceMap<Long>(connection, "memoizer:factorial")
 * val memoizer = map.asyncMemoizer { n -> CompletableFuture.supplyAsync { factorial(n) } }
 * val result = memoizer(10L).join()
 * ```
 *
 * @param K 키 타입
 * @param V 값 타입
 */
fun <K: Any, V: Any> LettuceMap<V>.asyncMemoizer(evaluator: (K) -> CompletionStage<V>): LettuceAsyncMemoizer<K, V> =
    LettuceAsyncMemoizer(this, evaluator)

/**
 * [LettuceMap]을 사용하는 비동기 메모이저 확장 함수입니다.
 *
 * ```kotlin
 * val memoizer = { n: Long -> CompletableFuture.supplyAsync { factorial(n) } }.asyncMemoizer(map)
 * ```
 */
fun <K: Any, V: Any> ((K) -> CompletionStage<V>).asyncMemoizer(map: LettuceMap<V>): LettuceAsyncMemoizer<K, V> =
    LettuceAsyncMemoizer(map, this)

/**
 * [LettuceMap]을 사용하여 함수 실행 결과를 [CompletableFuture] 기반으로 메모이제이션하는 구현체입니다.
 *
 * Redisson의 RedissonAsyncMemoizer와 동일한 인터페이스를 제공합니다.
 * 동일 JVM에서 동시 요청 시 in-flight 연산을 공유하여 중복 실행을 방지합니다.
 *
 * ```kotlin
 * val connection = redisClient.connect(LettuceLongCodec)
 * val map = LettuceMap<Long>(connection, "memoizer:factorial")
 * val memoizer = LettuceAsyncMemoizer(map) { n -> CompletableFuture.supplyAsync { factorial(n) } }
 * val result1 = memoizer(10L).join()  // 계산 후 Redis에 저장
 * val result2 = memoizer(10L).join()  // Redis에서 반환
 * ```
 *
 * @param K 키 타입
 * @param V 값 타입
 * @property map LettuceMap 인스턴스
 * @property evaluator 실행할 비동기 함수
 */
class LettuceAsyncMemoizer<K: Any, V: Any>(
    val map: LettuceMap<V>,
    val evaluator: (K) -> CompletionStage<V>,
): AsyncMemoizer<K, V> {

    companion object: KLogging()

    private val inFlight = ConcurrentHashMap<K, CompletableFuture<V>>()
    private val lock = ReentrantLock()

    private val writes = mutableSetOf<CompletableFuture<V>>()
    private var lastClear = CompletableFuture.completedFuture(Unit)

    override fun invoke(key: K): CompletableFuture<V> {
        // 1. in-flight 확인 또는 신규 등록 (Virtual Thread-safe)
        val promise = CompletableFuture<V>()
        val ready = lock.withLock {
            inFlight.putIfAbsent(key, promise)?.let { return it }
            lastClear
        }

        ready.thenCompose { map.getAsync(key.toString()) }
            .thenCompose { cached ->
                if (cached != null) {
                    CompletableFuture.completedFuture(cached)
                } else {
                    evaluator(key).toCompletableFuture()
                        .thenCompose { value -> publish(key, promise, value) }
                }
            }
            .whenComplete { result, error ->
                // 개선: key 단독 `remove(key)` 는 재진입으로 교체된 다른 promise 까지 제거할 수 있어
                //       ConcurrentHashMap.remove(key, value) 로 key+value atomic 제거를 사용한다.
                inFlight.remove(key, promise)
                if (error != null) promise.completeExceptionally(error)
                else promise.complete(result)
            }

        return promise
    }

    private fun publish(key: K, promise: CompletableFuture<V>, value: V): CompletableFuture<V> {
        val write = lock.withLock {
            if (inFlight[key] !== promise) return CompletableFuture.completedFuture(value)
            map.putIfAbsentAsync(key.toString(), value).thenCompose { isNew ->
                if (isNew) CompletableFuture.completedFuture(value)
                else map.getAsync(key.toString()).thenApply { it ?: value }
            }.also { writes.add(it) }
        }
        return write.whenComplete { _, _ -> lock.withLock { writes.remove(write) } }
    }

    override fun clear() {
        log.debug { "모든 메모이제이션 값 삭제: mapKey=${map.mapKey}" }
        // 발행을 시작한 쓰기만 기다린다. 다음 조회는 삭제가 완료된 뒤 시작한다.
        val deletion = lock.withLock {
            inFlight.clear()
            val pending = CompletableFuture.allOf(lastClear, *writes.toTypedArray())
            pending.handle { _, _ -> Unit }.thenCompose { map.clearAsync() }
                .also { lastClear = it.handle { _, _ -> Unit } }
        }
        deletion.join()
    }
}
