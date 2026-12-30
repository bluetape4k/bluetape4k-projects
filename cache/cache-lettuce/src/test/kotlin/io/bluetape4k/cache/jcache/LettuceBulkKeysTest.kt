package io.bluetape4k.cache.jcache

import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeGreaterThan
import io.bluetape4k.cache.RedisServers
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.util.UUID
import javax.cache.configuration.MutableCacheEntryListenerConfiguration
import javax.cache.event.CacheEntryCreatedListener
import javax.cache.event.CacheEntryUpdatedListener

class LettuceBulkKeysTest {

    private fun cache(codec: (String) -> String) =
        LettuceJCaching.cacheManagerOf(RedisServers.redisClient).createCache(
            "bulk-${UUID.randomUUID()}",
            lettuceCacheConfigOf<String, String>(keyCodec = codec, ttlSeconds = 60)
        )

    @ParameterizedTest
    @ValueSource(ints = [0, 1, 99, 100, 101])
    fun `조회와 저장에서 각 키를 한 번만 인코딩한다`(size: Int) {
        var calls = 0
        cache { key ->
            calls++
            key
        }.use { cache ->
            val entries = (0 until size).associate { "key-$it" to "v$it" }
            cache.putAll(entries)
            calls shouldBeEqualTo size
            calls = 0
            cache.getAll(entries.keys) shouldBeEqualTo entries
            calls shouldBeEqualTo size
            calls = 0
            cache.getAll(entries.keys + "missing") shouldBeEqualTo entries
            calls shouldBeEqualTo size + 1

            val updated = mutableListOf<String>()
            val listener = CacheEntryUpdatedListener<String, String> { events ->
                events.forEach { updated.add(it.key) }
            }
            cache.registerCacheEntryListener(MutableCacheEntryListenerConfiguration({ listener }, null, false, true))
            calls = 0
            cache.putAll(entries)
            calls shouldBeEqualTo size
            updated shouldBeEqualTo entries.keys.toList()
        }
    }

    @Test
    fun `같은 필드로 인코딩되는 원래 키와 생성 이벤트를 보존한다`() {
        cache { it.lowercase() }.use { cache ->
            val created = mutableListOf<String>()
            val listener = CacheEntryCreatedListener<String, String> { events ->
                events.forEach { created.add(it.key) }
            }
            cache.registerCacheEntryListener(MutableCacheEntryListenerConfiguration({ listener }, null, false, true))
            cache.putAll(linkedMapOf("A" to "first", "a" to "last"))
            RedisServers.redisClient.connect().use { connection ->
                connection.sync().ttl(cache.name) shouldBeGreaterThan 0L
            }
            created shouldBeEqualTo listOf("A", "a")
            cache.getAll(setOf("A", "a")) shouldBeEqualTo mapOf("A" to "last", "a" to "last")
        }
    }
}
