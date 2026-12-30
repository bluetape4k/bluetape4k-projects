package io.bluetape4k.cache.jcache

import io.bluetape4k.logging.KLogging
import io.bluetape4k.logging.debug
import io.bluetape4k.logging.warn
import io.bluetape4k.redis.lettuce.codec.LettuceBinaryCodec
import io.bluetape4k.redis.lettuce.codec.LettuceBinaryCodecs
import io.bluetape4k.redis.lettuce.map.LettuceMap
import java.time.Duration
import java.util.*
import java.util.concurrent.ConcurrentHashMap
import javax.cache.Cache
import javax.cache.CacheException
import javax.cache.CacheManager
import javax.cache.configuration.CacheEntryListenerConfiguration
import javax.cache.configuration.CompleteConfiguration
import javax.cache.configuration.Configuration
import javax.cache.event.CacheEntryCreatedListener
import javax.cache.event.CacheEntryEvent
import javax.cache.event.CacheEntryEventFilter
import javax.cache.event.CacheEntryListener
import javax.cache.event.CacheEntryRemovedListener
import javax.cache.event.CacheEntryUpdatedListener
import javax.cache.event.EventType
import javax.cache.integration.CacheLoaderException
import javax.cache.integration.CompletionListener
import javax.cache.processor.EntryProcessor
import javax.cache.processor.EntryProcessorException
import javax.cache.processor.EntryProcessorResult
import javax.cache.processor.MutableEntry

/**
 * Lettuce Redis hash를 기반으로 동작하는 JCache [javax.cache.Cache] 구현체입니다.
 *
 * ## 동작/계약
 * - 캐시 항목은 [LettuceMap]을 통해 Redis hash에 `hset/hget/hdel` 계열 명령으로 저장/조회합니다.
 * - [ttlSeconds]가 지정되면 Redis 8+에서는 `HSETEX` 후 hash key `EXPIRE`를 함께 갱신하고, 미지원 서버에서는 `HSET/HMSET + EXPIRE`로 fallback 합니다.
 * - `close()`는 JSR-107 명세에 따라 리소스만 해제하며, Redis hash 데이터는 **삭제하지 않습니다**.
 *   데이터 삭제가 필요하면 `close()` 전에 `clear()`를 명시적으로 호출하세요.
 * - 리소스 close 실패는 [CacheException]으로 호출자에게 전파하며, wrapper는 닫힌
 *   상태로 유지됩니다.
 * - 직렬화는 [codec]의 serializer로 처리하며, 기본값은 LZ4+Fory 기반 직렬화입니다.
 * - [LettuceCacheConfig.lockLeaseSeconds]로 EntryProcessor 락 lease를 조정할 수 있으며,
 *   lease 만료 후 도착한 stale commit은 원자적 소유권 검증에서 거부됩니다.
 */
class LettuceJCache<K: Any, V: Any>(
    private val map: LettuceMap<ByteArray>,
    private val keyCodec: (K) -> String = { it.toString() },
    private val keyDecoder: ((String) -> K)? = null,
    private val codec: LettuceBinaryCodec<*> = LettuceBinaryCodecs.default<Any>(),
    private val ttlSeconds: Long? = null,
    private val cacheManager: LettuceCacheManager,
    internal val configuration: Configuration<K, V>,
    private val closeResource: () -> Unit = {},
): Cache<K, V> {

    companion object: KLogging() {
        private const val READ_BATCH_SIZE = 100
    }

    private val cacheName: String get() = map.mapKey

    private val closed = kotlinx.atomicfu.atomic(false)

    private val loaderFactory = (configuration as? CompleteConfiguration<K, V>)?.cacheLoaderFactory
    private val loaderLock = Any()
    private val loader = lazy(loaderLock) {
        checkNotClosed()
        checkNotNull(loaderFactory?.create()) { "CacheLoader를 생성할 수 없습니다." }
    }

    private val listeners = ConcurrentHashMap<CacheEntryListenerConfiguration<K, V>, CacheEntryListener<K, V>>()

    private val ttlDuration: Duration? by lazy { ttlSeconds?.let(Duration::ofSeconds) }
    private val lockLeaseDuration: Duration by lazy {
        val leaseSeconds = (configuration as? LettuceCacheConfig<*, *>)?.lockLeaseSeconds
            ?: LettuceCacheConfig.DEFAULT_LOCK_LEASE_SECONDS
        Duration.ofSeconds(leaseSeconds)
    }

    private fun checkNotClosed() {
        check(!closed.value) { "LettuceCache[$cacheName]가 이미 닫혀 있습니다." }
    }

    /**
     * Redis hash 단위의 분산 락으로 JCache 쓰기 구간을 보호합니다.
     * EntryProcessor의 read-modify-write와 일반 쓰기가 서로 다른 Lettuce 연결에서
     * 실행되어도 같은 cacheName에 대해 직렬화되도록 호출마다 새 토큰을 사용합니다.
     */
    private fun <R> withWriteLock(block: () -> R): R {
        val token = UUID.randomUUID().toString().toByteArray()
        return map.withDistributedLock(token, leaseTime = lockLeaseDuration, block = block)
    }

    private fun <R> withEntryProcessorLock(block: (ByteArray) -> R): R {
        val token = UUID.randomUUID().toString().toByteArray()
        return map.withDistributedLock(token, leaseTime = lockLeaseDuration) {
            block(token)
        }
    }

    private fun encodeKey(key: K): String = keyCodec(key)

    private fun decodeKey(field: String): K {
        keyDecoder?.let { return it(field) }
        if (configuration.keyType == String::class.java) {
            @Suppress("UNCHECKED_CAST")
            return field as K
        }
        throw javax.cache.CacheException(
            "LettuceCache는 non-String key iterator/entry 탐색을 위해 keyDecoder가 필요합니다. keyType=${configuration.keyType.name}"
        )
    }

    private fun encodeValue(value: V): ByteArray = codec.serializer.serialize(value)

    private fun putTtl(field: String, value: ByteArray): Boolean {
        val added = map.putTtl(field, value, ttlDuration)
        map.refreshTtl(ttlDuration)
        return added
    }

    private fun putAllTtl(entries: Map<String, ByteArray>) {
        map.putAllTtl(entries, ttlDuration)
        map.refreshTtl(ttlDuration)
    }

    @Suppress("UNCHECKED_CAST")
    private fun decodeValue(bytes: ByteArray): V {
        val decoded = codec.serializer.deserialize<V>(bytes)
        return decoded ?: throw CacheException(
            "LettuceCache[$cacheName] 값 역직렬화 결과가 null입니다."
        )
    }

    override fun getName(): String = cacheName

    override fun getCacheManager(): CacheManager = cacheManager

    override fun <C: Configuration<K, V>> getConfiguration(clazz: Class<C>): C {
        @Suppress("UNCHECKED_CAST")
        return configuration as C
    }

    override fun get(key: K): V? {
        checkNotClosed()
        log.debug { "get: cacheName=$cacheName, key=$key" }
        val bytes = map.get(encodeKey(key)) ?: return null
        return decodeValue(bytes)
    }

    override fun getAll(keys: Set<K>): MutableMap<K, V> {
        checkNotClosed()
        val result = mutableMapOf<K, V>()
        val capacity = minOf(keys.size, READ_BATCH_SIZE)
        val batch = ArrayList<K>(capacity)
        val fields = ArrayList<String>(capacity)
        val iterator = keys.iterator()
        while (iterator.hasNext()) {
            batch.clear()
            fields.clear()
            while (batch.size < READ_BATCH_SIZE && iterator.hasNext()) {
                val key = iterator.next()
                batch.add(key)
                fields.add(encodeKey(key))
            }
            val fetched = map.getAll(fields)
            for (index in batch.indices) {
                fetched[fields[index]]?.let { result[batch[index]] = decodeValue(it) }
            }
        }
        return result
    }

    override fun containsKey(key: K): Boolean {
        checkNotClosed()
        return map.containsKey(encodeKey(key))
    }

    override fun put(key: K, value: V) {
        checkNotClosed()
        withWriteLock {
            log.debug { "put: cacheName=$cacheName, key=$key" }
            val field = encodeKey(key)
            val bytes = encodeValue(value)
            val existed = map.containsKey(field)

            putTtl(field, bytes)

            val eventType = if (existed) EventType.UPDATED else EventType.CREATED
            dispatchEvent(eventType, key, value)
        }
    }

    override fun getAndPut(key: K, value: V): V? {
        checkNotClosed()
        return withWriteLock {
            val field = encodeKey(key)
            val oldBytes = map.get(field)
            val existed = oldBytes != null
            val bytes = encodeValue(value)

            putTtl(field, bytes)

            val eventType = if (existed) EventType.UPDATED else EventType.CREATED
            dispatchEvent(eventType, key, value)

            oldBytes?.let { decodeValue(it) }
        }
    }

    override fun putAll(map: Map<out K, V>) {
        checkNotClosed()
        if (map.isEmpty()) return
        withWriteLock {
            val encodedMap = LinkedHashMap.newLinkedHashMap<String, ByteArray>(map.size)
            val fields = if (listeners.isEmpty()) null else HashMap.newHashMap<K, String>(map.size)
            map.forEach { (key, value) ->
                val field = encodeKey(key)
                encodedMap[field] = encodeValue(value)
                fields?.put(key, field)
            }
            val existing = fields?.let { this.map.getAll(encodedMap.keys) }
            putAllTtl(encodedMap)
            if (fields != null && existing != null) {
                map.forEach { (key, value) ->
                    val type = if (existing[fields.getValue(key)] != null) EventType.UPDATED else EventType.CREATED
                    dispatchEvent(type, key, value)
                }
            }
        }
    }

    override fun putIfAbsent(key: K, value: V): Boolean {
        checkNotClosed()
        return withWriteLock {
            val field = encodeKey(key)
            val bytes = encodeValue(value)
            val added = map.putIfAbsentTtl(field, bytes, ttlDuration)
            if (added) {
                dispatchEvent(EventType.CREATED, key, value)
            }
            added
        }
    }

    override fun remove(key: K): Boolean {
        checkNotClosed()
        return withWriteLock {
            val field = encodeKey(key)
            val removed = map.remove(field) > 0L
            if (removed) {
                dispatchEvent(EventType.REMOVED, key, null)
            }
            removed
        }
    }

    override fun remove(key: K, oldValue: V): Boolean {
        checkNotClosed()
        return withWriteLock {
            val field = encodeKey(key)
            val currentBytes = map.get(field) ?: return@withWriteLock false
            val currentValue = decodeValue(currentBytes)
            if (currentValue == oldValue) {
                val removed = map.remove(field) > 0L
                if (removed) dispatchEvent(EventType.REMOVED, key, null)
                removed
            } else {
                false
            }
        }
    }

    override fun getAndRemove(key: K): V? {
        checkNotClosed()
        return withWriteLock {
            val field = encodeKey(key)
            val bytes = map.get(field) ?: return@withWriteLock null
            map.remove(field)
            dispatchEvent(EventType.REMOVED, key, null)
            decodeValue(bytes)
        }
    }

    override fun replace(key: K, oldValue: V, newValue: V): Boolean {
        checkNotClosed()
        return withWriteLock {
            val field = encodeKey(key)
            val currentBytes = map.get(field) ?: return@withWriteLock false
            val currentValue = decodeValue(currentBytes)
            if (currentValue == oldValue) {
                val bytes = encodeValue(newValue)
                putTtl(field, bytes)
                dispatchEvent(EventType.UPDATED, key, newValue)
                true
            } else {
                false
            }
        }
    }

    override fun replace(key: K, value: V): Boolean {
        checkNotClosed()
        return withWriteLock {
            if (!containsKey(key)) return@withWriteLock false
            val field = encodeKey(key)
            val bytes = encodeValue(value)
            putTtl(field, bytes)
            dispatchEvent(EventType.UPDATED, key, value)
            true
        }
    }

    override fun getAndReplace(key: K, value: V): V? {
        checkNotClosed()
        return withWriteLock {
            val field = encodeKey(key)
            val oldBytes = map.get(field) ?: return@withWriteLock null
            val bytes = encodeValue(value)
            putTtl(field, bytes)
            dispatchEvent(EventType.UPDATED, key, value)
            decodeValue(oldBytes)
        }
    }

    override fun removeAll(keys: Set<K>) {
        checkNotClosed()
        if (keys.isEmpty()) return
        withWriteLock {
            keys.forEach { key ->
                val removed = map.remove(encodeKey(key)) > 0L
                if (removed) dispatchEvent(EventType.REMOVED, key, null)
            }
        }
    }

    override fun removeAll() {
        checkNotClosed()
        withWriteLock {
            val hasRemovedListener = listeners.values.any { it is CacheEntryRemovedListener<*, *> }
            if (!hasRemovedListener) {
                map.clear()
                return@withWriteLock
            }

            // 삭제 전에 모든 키를 디코딩해 잘못된 keyDecoder가 데이터를 일부만
            // 삭제하고 이벤트를 발행하지 못하는 상황을 막습니다.
            val fields = map.keySet().map { field -> field to decodeKey(field) }
            fields.forEach { (field, key) ->
                // 키를 조회한 뒤 만료될 수 있으므로 실제 삭제된 경우에만 이벤트를
                // 발행합니다.
                if (map.remove(field) > 0L) {
                    dispatchEvent(EventType.REMOVED, key, null)
                }
            }
        }
    }

    override fun clear() {
        checkNotClosed()
        withWriteLock { map.clear() }
    }

    override fun iterator(): MutableIterator<Cache.Entry<K, V>> {
        checkNotClosed()
        val allEntries = map.entries()
        val entries = mutableListOf<Cache.Entry<K, V>>()
        allEntries.forEach { (field, bytes) ->
            val key = decodeKey(field)
            val value = decodeValue(bytes)
            entries.add(object: Cache.Entry<K, V> {
                override fun getKey(): K = key
                override fun getValue(): V = value
                override fun <T> unwrap(clazz: Class<T>): T = clazz.cast(this)
            })
        }
        return entries.iterator()
    }

    /**
     * 설정된 로더로 요청한 키를 비동기 로드한다. 로더가 없으면 저장 없이 완료를 알린다.
     * 교체를 요청하지 않은 경우 로딩 중에 저장된 값도 보존한다.
     */
    @Suppress("TooGenericExceptionCaught")
    override fun loadAll(
        keys: Set<K>,
        replaceExistingValues: Boolean,
        completionListener: CompletionListener?,
    ) {
        checkNotClosed()
        val requested = keys.mapTo(LinkedHashSet(keys.size)) { Objects.requireNonNull(it) }
        if (requested.isEmpty() || loaderFactory == null) {
            completionListener?.onCompletion()
            return
        }

        Thread.startVirtualThread {
            try {
                if (!replaceExistingValues) requested.removeAll(getAll(requested).keys)
                if (requested.isNotEmpty()) loadEntries(requested, replaceExistingValues)
            } catch (e: Exception) {
                val failure = if (e is CacheException) e else CacheLoaderException(e)
                if (completionListener != null) completionListener.onException(failure)
                else log.warn(failure) { "LettuceJCache 비동기 로딩 실패: $cacheName" }
                return@startVirtualThread
            }
            completionListener?.onCompletion()
        }
    }

    private fun loadEntries(requested: Set<K>, replace: Boolean) {
        val loaded = loader.value.loadAll(requested).filterKeys { it in requested }
        if (replace) putAll(loaded)
        else loaded.forEach { (key, value) -> putIfAbsent(key, value) }
    }

    override fun registerCacheEntryListener(cacheEntryListenerConfiguration: CacheEntryListenerConfiguration<K, V>) {
        checkNotClosed()
        val listener = cacheEntryListenerConfiguration.cacheEntryListenerFactory?.create()
        if (listener != null) {
            @Suppress("UNCHECKED_CAST")
            listeners[cacheEntryListenerConfiguration] = listener as CacheEntryListener<K, V>
        }
    }

    override fun deregisterCacheEntryListener(cacheEntryListenerConfiguration: CacheEntryListenerConfiguration<K, V>) {
        listeners.remove(cacheEntryListenerConfiguration)
    }

    override fun <T: Any> invoke(
        key: K,
        entryProcessor: EntryProcessor<K, V, T>,
        vararg arguments: Any?,
    ): T {
        checkNotClosed()
        return withEntryProcessorLock { token ->
            val field = encodeKey(key)
            val entry = MutableEntryImpl(key, field)
            val result = try {
                entryProcessor.process(entry, *arguments)
            } catch (e: Exception) {
                throw EntryProcessorException(e)
            }
            entry.commit(token)
            result
        }
    }

    override fun <T: Any> invokeAll(
        keys: Set<K>,
        entryProcessor: EntryProcessor<K, V, T>,
        vararg arguments: Any?,
    ): MutableMap<K, EntryProcessorResult<T>> {
        checkNotClosed()
        val results = linkedMapOf<K, EntryProcessorResult<T>>()
        keys.forEach { key ->
            try {
                val value = invoke(key, entryProcessor, *arguments)
                results[key] = EntryProcessorResult { value }
            } catch (e: Exception) {
                results[key] = EntryProcessorResult { throw EntryProcessorException(e) }
            }
        }
        return results
    }

    override fun <T> unwrap(clazz: Class<T>): T {
        if (clazz.isAssignableFrom(javaClass)) return clazz.cast(this)
        throw IllegalArgumentException("Can't unwrap to $clazz")
    }

    override fun isClosed(): Boolean = closed.value

    @Suppress("TooGenericExceptionCaught")
    override fun close() {
        if (!closed.compareAndSet(expect = false, update = true)) return
        // JCache 명세: close()는 리소스를 해제하는 것이지 데이터를 삭제하는 것이 아님.
        // 데이터 삭제가 필요하면 close() 전에 clear()를 명시적으로 호출할 것.
        cacheManager.closeCache(this)
        try {
            try {
                closeResource()
            } finally {
                val resource = synchronized(loaderLock) {
                    if (loader.isInitialized()) loader.value as? AutoCloseable else null
                }
                resource?.close()
            }
        } catch (e: CacheException) {
            throw e
        } catch (e: Exception) {
            throw CacheException("LettuceCache[$cacheName] 리소스 close 중 오류가 발생했습니다.", e)
        }
    }

    private fun dispatchEvent(eventType: EventType, key: K, value: V?) {
        if (listeners.isEmpty()) return
        listeners.forEach { (cfg, listener) ->
            val event = object: CacheEntryEvent<K, V>(this, eventType) {
                override fun getKey(): K = key
                override fun getValue(): V? = value
                override fun getOldValue(): V? = null
                override fun isOldValueAvailable(): Boolean = false
                override fun <T> unwrap(clazz: Class<T>): T = clazz.cast(this)
            }

            @Suppress("UNCHECKED_CAST")
            val filter = cfg.cacheEntryEventFilterFactory?.create() as? CacheEntryEventFilter<K, V>
            if (filter == null || filter.evaluate(event)) {
                when (eventType) {
                    EventType.CREATED -> (listener as? CacheEntryCreatedListener<K, V>)?.onCreated(listOf(event))
                    EventType.UPDATED -> (listener as? CacheEntryUpdatedListener<K, V>)?.onUpdated(listOf(event))
                    EventType.REMOVED -> (listener as? CacheEntryRemovedListener<K, V>)?.onRemoved(listOf(event))
                    else              -> {}
                }
            }
        }
    }

    private inner class MutableEntryImpl(
        private val key: K,
        private val field: String,
    ): MutableEntry<K, V> {
        private var originalLoaded = false
        private var originalValue: V? = null
        private var exists = false
        private var updatedValue: V? = null
        private var removeRequested = false

        override fun getKey(): K = key

        override fun getValue(): V? {
            ensureLoaded()
            return when {
                removeRequested -> null
                updatedValue != null -> updatedValue
                else            -> originalValue
            }
        }

        override fun exists(): Boolean {
            ensureLoaded()
            return !removeRequested && (updatedValue != null || exists)
        }

        override fun remove() {
            ensureLoaded()
            updatedValue = null
            removeRequested = true
        }

        override fun setValue(value: V) {
            ensureLoaded()
            updatedValue = value
            removeRequested = false
        }

        override fun <T> unwrap(clazz: Class<T>): T = clazz.cast(this)

        fun commit(token: ByteArray) {
            ensureLoaded()
            when {
                removeRequested && exists -> {
                    check(map.removeIfLockOwned(field, token)) {
                        "LettuceCache[$cacheName] EntryProcessor commit을 적용할 때 분산 락 소유권을 잃었습니다."
                    }
                    dispatchEvent(EventType.REMOVED, key, null)
                }
                removeRequested -> Unit
                updatedValue != null      -> {
                    val value = updatedValue ?: return
                    check(map.putTtlIfLockOwned(field, encodeValue(value), ttlDuration, token)) {
                        "LettuceCache[$cacheName] EntryProcessor commit을 적용할 때 분산 락 소유권을 잃었습니다."
                    }
                    val eventType = if (exists) EventType.UPDATED else EventType.CREATED
                    dispatchEvent(eventType, key, value)
                }
            }
        }

        private fun ensureLoaded() {
            if (!originalLoaded) {
                val bytes = map.get(field)
                originalValue = bytes?.let(::decodeValue)
                exists = bytes != null
                originalLoaded = true
            }
        }
    }
}
