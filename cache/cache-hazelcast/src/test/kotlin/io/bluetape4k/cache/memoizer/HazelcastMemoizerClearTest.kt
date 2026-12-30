package io.bluetape4k.cache.memoizer

import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeNull
import io.bluetape4k.assertions.shouldBeSameInstanceAs
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.cache.HazelcastServers.hazelcastClient
import io.bluetape4k.concurrent.await
import io.bluetape4k.concurrent.get
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.seconds
import org.junit.jupiter.api.Test

class HazelcastMemoizerClearTest {

    @Test
    fun `동기 계산이 clear 후 캐시를 다시 채우지 않는다`() {
        val map = hazelcastClient.getMap<Int, Int>("memo:${UUID.randomUUID()}")
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val calls = AtomicInteger()
        val memo = HazelcastMemoizer<Int, Int>(map) {
            if (calls.incrementAndGet() == 1) {
                started.countDown()
                release.await(10.seconds).shouldBeTrue()
                10
            } else 20
        }
        try {
            val old = CompletableFuture.supplyAsync { memo(1) }
            started.await(5.seconds).shouldBeTrue()
            memo.clear()
            release.countDown()
            old.get(5.seconds) shouldBeEqualTo 10
            map[1].shouldBeNull()
            memo(1) shouldBeEqualTo 20
            memo(1) shouldBeEqualTo 20
            calls.get() shouldBeEqualTo 2
        } finally {
            release.countDown()
            map.destroy()
        }
    }

    @Test
    fun `이전 비동기 계산은 clear 후 등록된 계산을 제거하지 않는다`() {
        val map = hazelcastClient.getMap<Int, Int>("memo:${UUID.randomUUID()}")
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val fresh = CompletableFuture<Int>()
        val calls = AtomicInteger()
        val memo = AsyncHazelcastMemoizer<Int, Int>(map) {
            if (calls.incrementAndGet() == 1) {
                started.countDown()
                release.await(10.seconds).shouldBeTrue()
                10
            } else fresh.get(10.seconds)
        }
        try {
            val old = memo(1)
            started.await(5.seconds).shouldBeTrue()
            memo.clear()
            val next = memo(1)
            release.countDown()
            old.get(5.seconds) shouldBeEqualTo 10
            map[1].shouldBeNull()
            memo(1) shouldBeSameInstanceAs next
            fresh.complete(20)
            next.get(5.seconds) shouldBeEqualTo 20
            map[1] shouldBeEqualTo 20
            calls.get() shouldBeEqualTo 2
        } finally {
            release.countDown()
            fresh.complete(20)
            map.destroy()
        }
    }
}
