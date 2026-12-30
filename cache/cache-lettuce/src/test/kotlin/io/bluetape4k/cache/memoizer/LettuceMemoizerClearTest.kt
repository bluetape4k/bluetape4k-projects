package io.bluetape4k.cache.memoizer

import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeNull
import io.bluetape4k.assertions.shouldBeSameInstanceAs
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.cache.RedisServers
import io.bluetape4k.concurrent.await
import io.bluetape4k.concurrent.get
import io.bluetape4k.junit5.coroutines.runSuspendIO
import io.bluetape4k.redis.lettuce.LettuceClients
import io.bluetape4k.redis.lettuce.codec.LettuceIntCodec
import io.bluetape4k.redis.lettuce.map.LettuceMap
import io.bluetape4k.redis.lettuce.map.LettuceSuspendMap
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance

@TestInstance(TestInstance.Lifecycle.PER_METHOD)
class LettuceMemoizerClearTest {

    private val connection = LettuceClients.connect(RedisServers.redisClient, LettuceIntCodec)

    @AfterEach
    fun close() {
        connection.close()
    }

    @Test
    fun `동기 계산이 clear 후 캐시를 다시 채우지 않는다`() {
        val map = LettuceMap(connection, "memo:${UUID.randomUUID()}")
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val calls = AtomicInteger()
        val memo = LettuceMemoizer<Int, Int>(map) {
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
            map.get("1").shouldBeNull()
            memo(1) shouldBeEqualTo 20
            memo(1) shouldBeEqualTo 20
            calls.get() shouldBeEqualTo 2
        } finally {
            release.countDown()
            map.clear()
        }
    }

    @Test
    fun `이전 비동기 계산은 clear 후 등록된 계산을 제거하지 않는다`() {
        val map = LettuceMap(connection, "memo:${UUID.randomUUID()}")
        val started = CountDownLatch(1)
        val previous = CompletableFuture<Int>()
        val fresh = CompletableFuture<Int>()
        val calls = AtomicInteger()
        val memo = LettuceAsyncMemoizer<Int, Int>(map) {
            if (calls.incrementAndGet() == 1) {
                started.countDown()
                previous
            } else fresh
        }
        try {
            val old = memo(1)
            started.await(5.seconds).shouldBeTrue()
            memo.clear()
            val next = memo(1)
            previous.complete(10)
            old.get(5.seconds) shouldBeEqualTo 10
            map.get("1").shouldBeNull()
            memo(1) shouldBeSameInstanceAs next
            fresh.complete(20)
            next.get(5.seconds) shouldBeEqualTo 20
            map.get("1") shouldBeEqualTo 20
            calls.get() shouldBeEqualTo 2
        } finally {
            previous.complete(10)
            fresh.complete(20)
            map.clear()
        }
    }

    @Test
    fun `중단 함수가 clear 후 이전 값을 저장하지 않는다`() = runSuspendIO {
        val map = LettuceSuspendMap(connection, "memo:${UUID.randomUUID()}")
        val started = CompletableDeferred<Unit>()
        val previous = CompletableDeferred<Int>()
        var calls = 0
        val memo = LettuceSuspendMemoizer<Int, Int>(map) {
            if (++calls == 1) {
                started.complete(Unit)
                previous.await()
            } else 20
        }
        try {
            withTimeout(10.seconds) {
                val old = async { memo(1) }
                started.await()
                memo.clear()
                previous.complete(10)
                old.await() shouldBeEqualTo 10
                map.get("1").shouldBeNull()
                memo(1) shouldBeEqualTo 20
                memo(1) shouldBeEqualTo 20
                calls shouldBeEqualTo 2
                Unit
            }
        } finally {
            map.clear()
        }
    }
}
