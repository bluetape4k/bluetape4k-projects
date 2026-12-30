package io.bluetape4k.cache.nearcache

import com.github.benmanes.caffeine.cache.stats.CacheStats
import io.bluetape4k.logging.coroutines.KLoggingChannel
import io.bluetape4k.logging.debug
import io.bluetape4k.logging.warn
import io.bluetape4k.redis.lettuce.codec.LettuceBinaryCodecs
import io.bluetape4k.support.requireNotBlank
import io.lettuce.core.ExperimentalLettuceCoroutinesApi
import io.lettuce.core.KeyScanCursor
import io.lettuce.core.RedisClient
import io.lettuce.core.RedisNoScriptException
import io.lettuce.core.ScanArgs
import io.lettuce.core.ScanCursor
import io.lettuce.core.ScriptOutputType
import io.lettuce.core.SetArgs
import io.lettuce.core.api.StatefulRedisConnection
import io.lettuce.core.api.async.RedisAsyncCommands
import io.lettuce.core.api.coroutines
import io.lettuce.core.api.coroutines.RedisCoroutinesCommands
import io.lettuce.core.api.coroutines.multi
import io.lettuce.core.codec.RedisCodec
import kotlinx.atomicfu.atomic
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.future.await

/**
 * Lettuce 기반 Near Cache (2-tier cache) - Coroutine(Suspend) 구현.
 *
 * ## 아키텍처
 * ```
 * Application (suspend)
 *     |
 * [LettuceSuspendNearCache]
 *     |
 * +---+---+
 * |       |
 * Front   Back
 * Caffeine  Redis (via Lettuce Coroutines)
 *
 * Invalidation: Redis CLIENT TRACKING (RESP3) -> server push -> local invalidate
 * ```
 *
 * ## Key 격리 전략
 * Redis key는 `{cacheName}:{key}` 형태의 prefix를 사용한다.
 * - cacheName별 독립적인 key 공간 보장
 * - `clearAll()`은 SCAN으로 해당 cacheName의 key만 삭제 (FLUSHDB 금지)
 * - CLIENT TRACKING은 key 단위로 동작하여 정확한 invalidation 보장
 *
 * - Read: front hit → return / front miss → Redis GET → front populate → return
 * - Write: front put + Redis SET (write-through)
 * - Invalidation: RESP3 CLIENT TRACKING push → [LettuceCaffeineLocalCache.invalidate]
 *
 * @param V 값 타입 (키는 항상 String)
 */
@OptIn(ExperimentalLettuceCoroutinesApi::class)
class LettuceSuspendNearCache<V: Any>(
    redisClient: RedisClient,
    codec: RedisCodec<String, V> = LettuceBinaryCodecs.default(),
    private val config: LettuceNearCacheConfig<String, V> = LettuceNearCacheConfig(),
): SuspendNearCacheOperations<V> {

    companion object: KLoggingChannel() {
        // 개선: sync 구현과 동일하게 [NearCacheScripts.COMPARE_AND_SET] 를 재사용한다.
        //       매 호출마다 원문 전송 대신 EVALSHA → NOSCRIPT fallback 으로 네트워크 비용을 줄인다.
        private val COMPARE_AND_SET_SCRIPT = NearCacheScripts.COMPARE_AND_SET

        /**
         * String 키/값 타입의 Near Suspend Cache를 생성한다.
         */
        operator fun <V: Any> invoke(
            redisClient: RedisClient,
            config: LettuceNearCacheConfig<String, V> = LettuceNearCacheConfig(),
        ): LettuceSuspendNearCache<V> =
            LettuceSuspendNearCache(redisClient, LettuceBinaryCodecs.default(), config)
    }

    override val cacheName: String get() = config.cacheName

    private val closed = atomic(false)
    override val isClosed by closed

    private val backHitCount = atomic(0L)
    private val backMissCount = atomic(0L)

    private val setArgsPx: SetArgs? = config.redisTtl?.let { SetArgs.Builder.px(it) }
    private val setArgsNx: SetArgs = SetArgs.Builder.nx()
    private val setArgsNxPx: SetArgs? = config.redisTtl?.let { SetArgs.Builder.nx().px(it) }

    private val frontCache: LettuceLocalCache<String, V> = LettuceCaffeineLocalCache(config)
    private val connection: StatefulRedisConnection<String, V> = redisClient.connect(codec)
    private val commands: RedisCoroutinesCommands<String, V> = connection.coroutines()

    // 개선: `connection.async()` 는 호출마다 wrapper 를 생성할 수 있어, 핫 패스
    //       (`getAll`, `registerTrackingKey`, `registerTrackingKeys`) 에서 반복 호출을
    //       피하도록 한 번 획득해 재사용합니다.
    private val asyncCommands: RedisAsyncCommands<String, V> = connection.async()

    private val trackingListener: TrackingInvalidationListener<V> =
        TrackingInvalidationListener(frontCache, connection, config.cacheName)

    init {
        if (config.useRespProtocol3) {
            runCatching { trackingListener.start() }
                .onFailure { e ->
                    log.warn(e) { "CLIENT TRACKING start failed, cache will work without invalidation: ${e.message}" }
                }
        }
    }

    /**
     * 키에 대한 값을 조회한다.
     * - front hit → return
     * - front miss → Redis GET → front populate → return
     */
    override suspend fun get(key: String): V? {
        key.requireNotBlank("key")

        frontCache.get(key)?.let { return it }

        val backValue = commands.get(config.redisKey(key))

        return if (backValue != null) {
            backHitCount.incrementAndGet()
            frontCache.put(key, backValue)
            backValue
        } else {
            backMissCount.incrementAndGet()
            null
        }
    }

    /**
     * 여러 키에 대한 값을 한 번에 조회한다.
     */
    override suspend fun getAll(keys: Set<String>): Map<String, V> {
        val result = frontCache.getAll(keys).toMutableMap()
        val missedKeys = (keys - result.keys).toList()

        if (missedKeys.isNotEmpty()) {
            // 개선: 재사용 가능한 `asyncCommands` 를 사용해 wrapper 생성 비용을 제거한다.
            val values = asyncCommands
                .mget(*missedKeys.map(config::redisKey).toTypedArray())
                .await()
            values.forEachIndexed { index, keyValue ->
                if (keyValue.hasValue()) {
                    backHitCount.incrementAndGet()
                    val value = keyValue.value
                    val key = missedKeys[index]
                    result[key] = value
                    frontCache.put(key, value)
                } else {
                    backMissCount.incrementAndGet()
                }
            }
        }

        return result
    }

    /**
     * key-value를 저장한다 (write-through).
     * front cache + Redis SET (TTL 있으면 SETEX).
     *
     * write-through 후 async Redis GET을 fire-and-forget으로 실행해 CLIENT TRACKING을 활성화한다.
     */
    override suspend fun put(
        key: String,
        value: V,
    ) {
        key.requireNotBlank("key")
        setRedis(key, value)
        frontCache.put(key, value)
        registerTrackingKey(key)
    }

    /**
     * 여러 key-value를 한 번에 저장한다.
     */
    override suspend fun putAll(entries: Map<String, V>) {
        if (entries.isEmpty()) return

        val normalizedMap =
            entries.entries.associate { (key, value) ->
                key.requireNotBlank("key") to value
            }
        setRedisBulk(normalizedMap)
        frontCache.putAll(normalizedMap)
        registerTrackingKeys(normalizedMap.keys)
    }

    /**
     * 해당 키가 없을 때만 저장한다 (put-if-absent).
     * @return 기존 값(있었으면) 또는 null(새로 저장됨)
     */
    override suspend fun putIfAbsent(
        key: String,
        value: V,
    ): V? {
        val existing = get(key)
        if (existing != null) return existing

        val rKey = config.redisKey(key)
        val setted = setNxRedis(key, value) == "OK"
        return if (setted) {
            frontCache.put(key, value)
            registerTrackingKey(key)
            null
        } else {
            commands.get(rKey)
        }
    }

    /**
     * 키를 제거한다 (front + Redis).
     */
    override suspend fun remove(key: String) {
        frontCache.remove(key)
        // 개선: `DEL` → `UNLINK` 로 전환해 Redis 메인 스레드 블로킹을 회피한다.
        commands.unlink(config.redisKey(key))
    }

    /**
     * 여러 키를 한 번에 제거한다.
     */
    override suspend fun removeAll(keys: Set<String>) {
        frontCache.removeAll(keys)
        val rKeys = keys.map { config.redisKey(it) }.toTypedArray()
        // 개선: 대량 삭제에서 non-blocking `UNLINK` 가 p99 latency 에 유리하다.
        commands.unlink(*rKeys)
    }

    /**
     * 기존 값을 새 값으로 교체한다.
     * @return 교체 성공 여부
     */
    override suspend fun replace(
        key: String,
        value: V,
    ): Boolean {
        commands.get(config.redisKey(key)) ?: return false
        val ok = commands.set(config.redisKey(key), value, SetArgs.Builder.xx()) != null
        if (ok) {
            frontCache.put(key, value)
            registerTrackingKey(key)
        }
        return ok
    }

    /**
     * 기존 값이 oldValue와 같을 때만 newValue로 교체한다.
     */
    override suspend fun replace(
        key: String,
        oldValue: V,
        newValue: V,
    ): Boolean {
        // 개선: EVALSHA 우선 → NOSCRIPT 발생 시 원문 전송으로 fallback.
        //       SHA1 은 생성 시점에 캐시되고 재사용되므로 매 호출마다 원문을 전송하지 않는다.
        val rKey = config.redisKey(key)
        val result: Long = try {
            commands.evalsha<Long>(
                COMPARE_AND_SET_SCRIPT.sha1,
                ScriptOutputType.INTEGER,
                arrayOf(rKey),
                oldValue,
                newValue
            ).also { if (it == null) log.warn { "CAS evalsha returned null for key=$rKey — treating as not-replaced" } }
                ?: 0L
        } catch (_: RedisNoScriptException) {
            commands.eval<Long>(
                COMPARE_AND_SET_SCRIPT.source,
                ScriptOutputType.INTEGER,
                arrayOf(rKey),
                oldValue,
                newValue
            ).also { if (it == null) log.warn { "CAS eval returned null for key=$rKey — treating as not-replaced" } }
                ?: 0L
        }
        val replaced = result == 1L
        if (replaced) {
            frontCache.put(key, newValue)
            registerTrackingKey(key)
        }
        return replaced
    }

    /**
     * 조회 후 제거한다.
     */
    override suspend fun getAndRemove(key: String): V? {
        val value = get(key)
        if (value != null) remove(key)
        return value
    }

    /**
     * 조회 후 교체한다.
     */
    override suspend fun getAndReplace(
        key: String,
        value: V,
    ): V? {
        val existing = get(key) ?: return null
        put(key, value)
        return existing
    }

    /**
     * 해당 키가 캐시에 존재하는지 확인한다 (front or Redis).
     */
    override suspend fun containsKey(key: String): Boolean {
        return frontCache.containsKey(key) || (commands.exists(config.redisKey(key)) ?: 0L) > 0L
    }

    /**
     * 로컬 캐시만 비운다 (Redis 유지).
     */
    override fun clearLocal() {
        frontCache.clear()
    }

    private suspend fun clearBackCache() {
        val pattern = "${config.cacheName}:*"
        var cursor: ScanCursor = ScanCursor.INITIAL
        var finished = false
        while (!finished) {
            val result: KeyScanCursor<String>? = commands.scan(cursor, ScanArgs.Builder.matches(pattern).limit(100))
            if (result != null) {
                if (result.keys.isNotEmpty()) {
                    // 개선: 대량 SCAN 결과 일괄 삭제에 non-blocking `UNLINK` 를 사용한다.
                    commands.unlink(*result.keys.toTypedArray())
                }
                finished = result.isFinished
                cursor = result
            } else {
                finished = true
            }
        }
    }

    /**
     * 로컬 캐시 + Redis를 모두 비운다.
     * SCAN으로 이 cacheName의 key만 삭제한다 (다른 cacheName의 데이터 보존).
     */
    override suspend fun clearAll() {
        clearLocal()
        clearBackCache()
    }

    /**
     * 로컬 캐시의 추정 크기.
     */
    override fun localCacheSize(): Long = frontCache.estimatedSize()

    /**
     * Redis에서 이 cacheName에 속한 key의 개수를 반환한다.
     */
    override suspend fun backCacheSize(): Long {
        val pattern = "${config.cacheName}:*"
        var count = 0L
        var cursor: ScanCursor = ScanCursor.INITIAL
        var finished = false
        while (!finished) {
            val result: KeyScanCursor<String>? = commands.scan(cursor, ScanArgs.Builder.matches(pattern).limit(100))
            if (result != null) {
                count += result.keys.size
                finished = result.isFinished
                cursor = result
            } else {
                finished = true
            }
        }
        return count
    }

    /**
     * NearCache 통계 스냅샷을 반환한다.
     * [LettuceNearCacheConfig.recordStats]가 true일 때 로컬 hit/miss/eviction이 유효하다.
     */
    override fun stats(): NearCacheStatistics {
        val caffeineStats = frontCache.stats()
        return DefaultNearCacheStatistics(
            localHits = caffeineStats?.hitCount() ?: 0L,
            localMisses = caffeineStats?.missCount() ?: 0L,
            localSize = localCacheSize(),
            localEvictions = caffeineStats?.evictionCount() ?: 0L,
            backHits = backHitCount.value,
            backMisses = backMissCount.value
        )
    }

    /**
     * 로컬 캐시(Caffeine) 통계. [LettuceNearCacheConfig.recordStats]가 true일 때만 유효한 값을 반환한다.
     */
    fun localStats(): CacheStats? = frontCache.stats()

    /**
     * 모든 리소스를 정리하고 연결을 닫는다.
     */
    override suspend fun close() {
        if (closed.compareAndSet(expect = false, update = true)) {
            closeResource("trackingListener") { trackingListener.close() }
            closeResource("connection") { connection.close() }
            closeResource("frontCache") { frontCache.close() }
            log.debug { "LettuceSuspendNearCache [${config.cacheName}] closed" }
        }
    }

    private inline fun closeResource(
        resourceName: String,
        block: () -> Unit,
    ) {
        try {
            block()
        } catch (e: CancellationException) {
            // 방어적으로라도 취소 신호는 일반 close 실패처럼 삼키지 않는다.
            throw e
        } catch (e: Exception) {
            log.warn(e) { "LettuceSuspendNearCache resource close failed. cacheName=$cacheName, resource=$resourceName" }
        }
    }

    private suspend inline fun setRedis(
        key: String,
        value: V,
    ): String? {
        val rKey = config.redisKey(key)
        return if (setArgsPx != null) {
            commands.set(rKey, value, setArgsPx)
        } else {
            commands.set(rKey, value)
        }
    }

    private suspend fun setNxRedis(
        key: String,
        value: V,
    ): String? {
        val rKey = config.redisKey(key)
        return if (setArgsNxPx != null) {
            commands.set(rKey, value, setArgsNxPx)
        } else {
            commands.set(rKey, value, setArgsNx)
        }
    }

    private suspend fun registerTrackingKey(key: String) {
        // CLIENT TRACKING 활성화: await을 사용해 GET이 Redis에 처리된 후 반환한다.
        // fire-and-forget 방식은 외부 SET이 tracking GET보다 먼저 Redis에 도착하는 경쟁 조건을 유발한다.
        asyncCommands.get(config.redisKey(key)).await()
    }

    private suspend fun setRedisBulk(map: Map<String, V>) {
        val redisMap = map.entries.associate { (key, value) -> config.redisKey(key) to value }

        if (setArgsPx != null) {
            commands.multi {
                redisMap.forEach { (redisKey, value) ->
                    set(redisKey, value, setArgsPx)
                }
            }
        } else {
            val status = commands.mset(redisMap)
            check(status == "OK") { "Redis MSET failed for cacheName=${config.cacheName}: $status" }
        }
    }

    private suspend fun registerTrackingKeys(keys: Collection<String>) {
        if (keys.isEmpty()) return
        asyncCommands.mget(*keys.map(config::redisKey).toTypedArray()).await()
    }
}
