package io.bluetape4k.cache.jcache

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeSameInstanceAs
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.concurrent.await
import io.bluetape4k.concurrent.get
import io.mockk.every
import io.mockk.mockk
import org.awaitility.kotlin.atMost
import org.awaitility.kotlin.await
import org.awaitility.kotlin.until
import org.junit.jupiter.api.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import javax.cache.Cache
import javax.cache.CacheException
import javax.cache.CacheManager
import javax.cache.configuration.Configuration
import kotlin.time.Duration.Companion.seconds

class JCacheCreationTest {

    @Test
    fun `생성 중 다른 매니저와 다른 이름의 조회는 기다리지 않는다`() {
        val manager = mockk<CacheManager>()
        val other = mockk<CacheManager>()
        val cache = mockk<Cache<String, String>>()
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        every { manager.getCache("a", String::class.java, String::class.java) } returns null
        every { manager.createCache("a", any<Configuration<String, String>>()) } answers {
            started.countDown()
            release.await(10.seconds).shouldBeTrue()
            cache
        }
        every { manager.getCache("b", String::class.java, String::class.java) } returns cache
        every { other.getCache("a", String::class.java, String::class.java) } returns cache

        val first = FutureTask { manager.getOrCreate<String, String>("a") }
        Thread.startVirtualThread(first)
        try {
            started.await(5.seconds).shouldBeTrue()
            val independent = FutureTask {
                other.getOrCreate<String, String>("a") shouldBeSameInstanceAs cache
                manager.getOrCreate<String, String>("b") shouldBeSameInstanceAs cache
            }
            Thread.startVirtualThread(independent)
            independent.get(3.seconds)
        } finally {
            release.countDown()
        }
        first.get(5.seconds) shouldBeSameInstanceAs cache
    }

    @Test
    fun `생성 실패 후 재시도하는 동시 호출은 하나의 캐시를 받는다`() {
        val manager = mockk<CacheManager>()
        val cache = mockk<Cache<String, String>>()
        val created = AtomicReference<Cache<String, String>>()
        val attempts = AtomicInteger()
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val failure = CacheException("creation failed")
        every { manager.getCache("a", String::class.java, String::class.java) } answers { created.get() }
        every { manager.createCache("a", any<Configuration<String, String>>()) } answers {
            if (attempts.incrementAndGet() == 1) throw failure
            started.countDown()
            release.await(10.seconds).shouldBeTrue()
            created.set(cache)
            cache
        }

        fun request() = manager.getOrCreate<String, String>("a")
        assertFailsWith<CacheException> { request() } shouldBeSameInstanceAs failure
        val first = FutureTask { request() }
        val second = FutureTask { request() }
        Thread.startVirtualThread(first)
        try {
            started.await(5.seconds).shouldBeTrue()
            val thread = Thread.startVirtualThread(second)
            await atMost 5.seconds until { thread.state == Thread.State.WAITING }
        } finally {
            release.countDown()
        }
        first.get(5.seconds) shouldBeSameInstanceAs cache
        second.get(5.seconds) shouldBeSameInstanceAs cache
        attempts.get() shouldBeEqualTo 2
    }
}
