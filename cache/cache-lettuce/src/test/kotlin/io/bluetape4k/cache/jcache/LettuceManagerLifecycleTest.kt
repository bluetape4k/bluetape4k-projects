package io.bluetape4k.cache.jcache

import io.bluetape4k.assertions.shouldBeFalse
import io.bluetape4k.assertions.shouldBeSameInstanceAs
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.assertions.shouldNotBeSameInstanceAs
import io.bluetape4k.concurrent.get
import io.lettuce.core.RedisClient
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.util.concurrent.Executors
import kotlin.time.Duration.Companion.seconds
import org.junit.jupiter.api.Test

class LettuceManagerLifecycleTest {

    @Test
    fun `닫힌 매니저는 등록에서 제거되어 열린 새 매니저를 반환한다`() {
        val client = mockk<RedisClient>(relaxed = true)

        val first = LettuceJCaching.cacheManagerOf(client)
        first shouldBeSameInstanceAs LettuceJCaching.cacheManagerOf(client)
        first.isClosed.shouldBeFalse()

        first.close()

        val reopened = LettuceJCaching.cacheManagerOf(client)
        reopened shouldNotBeSameInstanceAs first
        reopened.isClosed.shouldBeFalse()

        reopened.close()
    }

    @Test
    fun `반복 close는 안전하고 외부 RedisClient를 종료하지 않는다`() {
        val client = mockk<RedisClient>(relaxed = true)
        val manager = LettuceJCaching.cacheManagerOf(client)

        manager.close()
        manager.close()

        manager.isClosed.shouldBeTrue()
        verify(exactly = 0) { client.shutdown() }
        verify(exactly = 0) { client.shutdown(any(), any()) }
    }

    @Test
    fun `동시에 재조회해도 닫힌 매니저가 다시 노출되지 않는다`() {
        val client = mockk<RedisClient>(relaxed = true)
        val first = LettuceJCaching.cacheManagerOf(client)
        first.close()

        val executor = Executors.newFixedThreadPool(8)
        try {
            val managers = (1..32).map {
                executor.submit<LettuceCacheManager> { LettuceJCaching.cacheManagerOf(client) }
            }.map { it.get(5.seconds) }

            managers.forEach { manager -> manager.isClosed.shouldBeFalse() }
            managers.drop(1).forEach { it shouldBeSameInstanceAs managers.first() }
            managers.first().close()
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun `이전 매니저가 닫히는 동안 등록한 새 매니저는 그대로 유지된다`() {
        val client = mockk<RedisClient>()
        val first = LettuceJCaching.cacheManagerOf(client)
        val cache = mockk<LettuceJCache<String, String>>()
        lateinit var replacement: LettuceCacheManager
        every { cache.close() } answers {
            replacement = LettuceJCaching.cacheManagerOf(client)
        }
        val field = LettuceCacheManager::class.java.getDeclaredField("caches").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val caches = field.get(first) as MutableMap<String, LettuceJCache<*, *>>
        caches["closing"] = cache

        first.close()
        replacement.use {
            it shouldNotBeSameInstanceAs first
            LettuceJCaching.cacheManagerOf(client) shouldBeSameInstanceAs it
        }
    }
}
