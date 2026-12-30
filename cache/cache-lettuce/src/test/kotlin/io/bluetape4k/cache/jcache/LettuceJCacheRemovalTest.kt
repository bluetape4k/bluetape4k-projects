package io.bluetape4k.cache.jcache

import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeEmpty
import io.bluetape4k.assertions.shouldBeFalse
import io.bluetape4k.assertions.shouldBeNull
import io.bluetape4k.assertions.shouldHaveSize
import io.bluetape4k.cache.RedisServers
import io.bluetape4k.codec.Base58
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.net.URI
import javax.cache.event.CacheEntryRemovedListener
import javax.cache.configuration.MutableCacheEntryListenerConfiguration

class LettuceJCacheRemovalTest {

    private val provider = jcachingProvider<LettuceCachingProvider>()
    private val manager = provider.getCacheManager(URI(RedisServers.redis.url), null)
    private lateinit var cache: LettuceJCache<String, String>

    @BeforeEach
    fun setUp() {
        cache = manager.createCache(
            "remove-all-" + Base58.randomString(8),
            lettuceCacheConfigOf<String, String>(keyCodec = { it })
        ) as LettuceJCache<String, String>
    }

    @AfterEach
    fun tearDown() {
        cache.close()
    }

    @Test
    fun `removeAll without listeners clears silently`() {
        cache.putAll(mapOf("a" to "1", "b" to "2"))

        cache.removeAll()

        cache.get("a").shouldBeNull()
        cache.get("b").shouldBeNull()
    }

    @Test
    fun `empty removeAll with listener publishes no events`() {
        val removed = mutableListOf<String>()
        registerRemovedListener(removed)

        cache.removeAll()

        removed.shouldBeEmpty()
    }

    @Test
    fun `removeAll with listener publishes one removed event per existing entry`() {
        val removed = mutableListOf<String>()
        registerRemovedListener(removed)
        cache.putAll(mapOf("a" to "1", "b" to "2", "c" to "3"))

        cache.removeAll()

        removed.toSet() shouldBeEqualTo setOf("a", "b", "c")
        removed shouldHaveSize 3
        cache.iterator().hasNext().shouldBeFalse()
    }

    @Test
    fun `removeAll publishes only entries that still exist`() {
        val removed = mutableListOf<String>()
        registerRemovedListener(removed)
        cache.putAll(mapOf("a" to "1", "b" to "2"))
        cache.remove("b")
        removed.clear()

        cache.removeAll()

        removed shouldBeEqualTo listOf("a")
        cache.get("a").shouldBeNull()
    }

    @Test
    fun `removeAll decodes non String keys before deleting`() {
        val intCache = manager.createCache(
            "remove-all-int-" + Base58.randomString(8),
            lettuceCacheConfigOf<Int, String>(keyDecoder = String::toInt)
        ) as LettuceJCache<Int, String>
        try {
            val removed = mutableListOf<Int>()
            val listener = CacheEntryRemovedListener<Int, String> { events ->
                events.forEach { event -> removed += event.key }
            }
            intCache.registerCacheEntryListener(
                MutableCacheEntryListenerConfiguration({ listener }, null, false, true)
            )
            intCache.putAll(mapOf(1 to "one", 2 to "two"))

            intCache.removeAll()

            removed.toSet() shouldBeEqualTo setOf(1, 2)
            removed shouldHaveSize 2
            intCache.get(1).shouldBeNull()
            intCache.get(2).shouldBeNull()
        } finally {
            intCache.close()
        }
    }

    @Test
    fun `clear remains silent when a removed listener is registered`() {
        val removed = mutableListOf<String>()
        registerRemovedListener(removed)
        cache.putAll(mapOf("a" to "1", "b" to "2"))
        removed.clear()

        cache.clear()

        removed.shouldBeEmpty()
        cache.get("a").shouldBeNull()
        cache.get("b").shouldBeNull()
    }

    private fun registerRemovedListener(removed: MutableList<String>) {
        val listener = CacheEntryRemovedListener<String, String> { events ->
            events.forEach { event -> removed += event.key }
        }
        cache.registerCacheEntryListener(
            MutableCacheEntryListenerConfiguration({ listener }, null, false, true)
        )
    }
}
