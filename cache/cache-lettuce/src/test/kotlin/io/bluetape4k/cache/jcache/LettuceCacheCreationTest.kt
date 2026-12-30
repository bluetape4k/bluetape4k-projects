package io.bluetape4k.cache.jcache

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeSameInstanceAs
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.cache.RedisServers
import io.bluetape4k.concurrent.await
import io.bluetape4k.concurrent.get
import io.lettuce.core.RedisClient
import io.lettuce.core.RedisConnectionException
import io.mockk.every
import io.mockk.mockk
import org.awaitility.kotlin.atMost
import org.awaitility.kotlin.await
import org.awaitility.kotlin.until
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.atomic.AtomicInteger
import javax.cache.CacheException
import javax.cache.configuration.MutableConfiguration
import kotlin.time.Duration.Companion.seconds

class LettuceCacheCreationTest {

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `서로 다른 오버로드가 같은 이름의 연결을 한 번만 연다`(customFirst: Boolean) {
        val client = mockk<RedisClient>()
        val redis = RedisServers.redisClient
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val attempts = AtomicInteger()
        every { client.connect() } answers { redis.connect() }
        every { client.connect(LettuceCacheManager.STRING_BYTES_CODEC) } answers {
            if (attempts.incrementAndGet() == 1) {
                started.countDown()
                release.await(15.seconds).shouldBeTrue()
            }
            redis.connect(LettuceCacheManager.STRING_BYTES_CODEC)
        }

        // 기본 JCache 설정의 실제 타입은 Object이므로 이름 기반 조회 계약도 검증한다.
        val config = MutableConfiguration<String, String>()
        fun request(custom: Boolean) = if (custom) {
            LettuceJCaching.getOrCreate(client, "same", config)
        } else {
            LettuceJCaching.getOrCreate<String, String>(client, "same")
        }

        LettuceJCaching.cacheManagerOf(client).use { manager ->
            val first = FutureTask { request(customFirst) }
            val second = FutureTask { request(!customFirst) }
            Thread.startVirtualThread(first)
            try {
                started.await(5.seconds).shouldBeTrue()
                val thread = Thread.startVirtualThread(second)
                await atMost 5.seconds until { second.isDone || thread.state == Thread.State.WAITING }
                val other = FutureTask { LettuceJCaching.getOrCreate(client, "other", config) }
                Thread.startVirtualThread(other)
                other.get(5.seconds) shouldBeSameInstanceAs manager.getCache<String, String>("other")
            } finally {
                release.countDown()
            }
            first.get(5.seconds) shouldBeSameInstanceAs second.get(5.seconds)
            attempts.get() shouldBeEqualTo 2
            assertFailsWith<CacheException> { manager.createCache("same", config) }
        }
    }

    @Test
    fun `연결 오류를 그대로 전달하고 같은 이름으로 재시도한다`() {
        val client = mockk<RedisClient>()
        val error = RedisConnectionException("offline")
        every { client.connect(LettuceCacheManager.STRING_BYTES_CODEC) } throws error
        LettuceJCaching.cacheManagerOf(client).use {
            repeat(2) {
                assertFailsWith<RedisConnectionException> {
                    LettuceJCaching.getOrCreate<String, String>(client, "offline")
                } shouldBeSameInstanceAs error
            }
        }
    }
}
