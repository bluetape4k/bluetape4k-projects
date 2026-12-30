package io.bluetape4k.cache.jcache

import io.bluetape4k.support.requireNotBlank
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.locks.ReentrantLock
import javax.cache.Cache
import javax.cache.CacheManager
import javax.cache.configuration.Configuration
import kotlin.concurrent.withLock

private class CreationKey(val manager: CacheManager, val name: String) {
    override fun equals(other: Any?): Boolean =
        other is CreationKey && manager === other.manager && name == other.name

    override fun hashCode(): Int = 31 * System.identityHashCode(manager) + name.hashCode()
}

private class CreationLock {
    val lock = ReentrantLock()
    var users = 0
}

private val creationLocks = ConcurrentHashMap<CreationKey, CreationLock>()

@PublishedApi
internal fun <T> CacheManager.withCreationLock(name: String, action: () -> T): T {
    val key = CreationKey(this, name)
    // 잠금을 기다리는 호출자도 포함해야 마지막 사용자가 나갈 때까지 같은 잠금이 유지된다.
    val entry = checkNotNull(creationLocks.compute(key) { _, current ->
        (current ?: CreationLock()).also { it.users++ }
    })
    try {
        return entry.lock.withLock(action)
    } finally {
        creationLocks.computeIfPresent(key) { _, current ->
            if (--current.users == 0) null else current
        }
    }
}

/**
 * 이름만으로 조회할 수 있는 공급자에서 같은 이름의 캐시 생성을 한 번만 진행한다.
 * 캐시가 없을 때만 [configuration]을 호출한다. 기존 캐시의 타입은 호출자가 보장해야 한다.
 * 명시적으로 키와 값 타입을 검사하는 공급자에서는 [getOrCreate]를 사용한다.
 */
fun <K: Any, V: Any> CacheManager.getOrCreateByName(
    cacheName: String,
    configuration: () -> Configuration<K, V>,
): Cache<K, V> {
    cacheName.requireNotBlank("cacheName")
    getCache<K, V>(cacheName)?.let { return it }
    return withCreationLock(cacheName) {
        getCache<K, V>(cacheName) ?: createCache(cacheName, configuration())
    }
}
