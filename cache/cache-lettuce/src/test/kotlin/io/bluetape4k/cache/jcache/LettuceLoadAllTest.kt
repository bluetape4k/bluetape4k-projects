package io.bluetape4k.cache.jcache

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeNull
import io.bluetape4k.assertions.shouldBeSameInstanceAs
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.assertions.shouldBeZero
import io.bluetape4k.cache.RedisServers
import io.bluetape4k.concurrent.await
import io.bluetape4k.concurrent.get
import org.junit.jupiter.api.Test
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import javax.cache.Cache
import javax.cache.integration.CacheLoader
import javax.cache.integration.CacheLoaderException
import javax.cache.integration.CompletionListener
import kotlin.time.Duration.Companion.seconds

class LettuceLoadAllTest {

    private class Completion: CompletionListener {
        val calls = AtomicInteger()
        val result = CompletableFuture<Exception?>()

        override fun onCompletion() {
            calls.incrementAndGet()
            result.complete(null)
        }

        override fun onException(e: Exception) {
            calls.incrementAndGet()
            result.complete(e)
        }

        fun awaitResult(): Exception? = result.get(5.seconds).also { calls.get() shouldBeEqualTo 1 }
    }

    private fun cache(load: ((Set<String>) -> Map<String, String>)? = null): Cache<String, String> {
        val config = lettuceCacheConfigOf<String, String>(ttlSeconds = 60)
        if (load != null) {
            config.setCacheLoaderFactory {
                object: CacheLoader<String, String> {
                    override fun load(key: String): String = error("단건 로딩은 사용하지 않는다")
                    override fun loadAll(keys: Iterable<String>) = load.invoke(keys.toSet())
                }
            }
        }
        return LettuceJCaching.cacheManagerOf(RedisServers.redisClient).createCache("load-${UUID.randomUUID()}", config)
    }

    @Test
    fun `교체 옵션에 따라 필요한 키만 로드하고 누락된 값은 만들지 않는다`() {
        val requests = mutableListOf<Set<String>>()
        cache { keys ->
            requests.add(keys)
            keys.filterNot { it == "missing" }.associateWith { "loaded" } + ("extra" to "ignore")
        }.use { cache ->
            cache.put("old", "kept")
            val keys = setOf("old", "new", "missing")
            val first = Completion()
            cache.loadAll(keys, false, first)
            first.awaitResult().shouldBeNull()
            cache.getAll(keys) shouldBeEqualTo mapOf("old" to "kept", "new" to "loaded")
            cache.get("extra").shouldBeNull()
            val second = Completion()
            cache.loadAll(keys, true, second)
            second.awaitResult().shouldBeNull()
            cache.get("old") shouldBeEqualTo "loaded"
            requests shouldBeEqualTo listOf(setOf("new", "missing"), keys)
        }
    }

    @Test
    fun `로더가 없으면 그대로 완료하고 닫힌 캐시는 콜백 없이 거부한다`() {
        val cache = cache()
        val done = Completion()
        cache.use {
            it.loadAll(setOf("a"), true, done)
            done.awaitResult().shouldBeNull()
            it.get("a").shouldBeNull()
            it.loadAll(emptySet(), false, null)
        }
        val closed = Completion()
        assertFailsWith<IllegalStateException> { cache.loadAll(setOf("a"), false, closed) }
        closed.calls.get().shouldBeZero()
    }

    @Test
    fun `로더 실패는 원인을 한 번만 전달한다`() {
        val error = CacheLoaderException("failed")
        cache { throw error }.use {
            val done = Completion()
            it.loadAll(setOf("a"), false, done)
            done.awaitResult() shouldBeSameInstanceAs error
            it.get("a").shouldBeNull()
        }
    }

    @Test
    fun `로딩 중 저장된 값은 교체하지 않는다`() {
        val started = CountDownLatch(1)
        val resume = CountDownLatch(1)
        cache {
            started.countDown()
            resume.await(10.seconds).shouldBeTrue()
            mapOf("a" to "loaded")
        }.use {
            val done = Completion()
            it.loadAll(setOf("a"), false, done)
            try {
                started.await(5.seconds).shouldBeTrue()
                it.put("a", "concurrent")
            } finally {
                resume.countDown()
            }
            done.awaitResult().shouldBeNull()
            it.get("a") shouldBeEqualTo "concurrent"
        }
    }
}
