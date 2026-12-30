package io.bluetape4k.cache.memoizer

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeNull
import io.bluetape4k.assertions.shouldBeSameInstanceAs
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.cache.RedisServers.randomName
import io.bluetape4k.cache.RedisServers.redisson
import io.bluetape4k.concurrent.await
import io.bluetape4k.concurrent.get
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.redisson.client.codec.IntegerCodec
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.seconds

@TestInstance(TestInstance.Lifecycle.PER_METHOD)
class RedissonMemoizerConcurrencyTest {

    private val map = redisson.getMap<Int, Int>(randomName(), IntegerCodec())

    @AfterEach
    fun cleanup() {
        map.delete()
    }

    @Test
    fun `서로 다른 키는 첫 평가가 끝나기 전에 함께 진입한다`() {
        val entered = CountDownLatch(2)
        val release = CountDownLatch(1)
        val memo = map.memoizer { key ->
            entered.countDown()
            release.await(10.seconds).shouldBeTrue()
            key * 10
        }
        Executors.newVirtualThreadPerTaskExecutor().use { pool ->
            val first = pool.submit<Int> { memo(1) }
            val second = pool.submit<Int> { memo(2) }
            try {
                entered.await(3.seconds).shouldBeTrue()
            } finally {
                release.countDown()
            }
            first.get(5.seconds) shouldBeEqualTo 10
            second.get(5.seconds) shouldBeEqualTo 20
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun `clear 이전 계산은 새 요청 유무와 관계없이 저장하지 않는다`(reload: Boolean) {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val calls = AtomicInteger()
        val memo = map.memoizer {
            val round = calls.incrementAndGet()
            if (round == 1) {
                entered.countDown()
                release.await(10.seconds).shouldBeTrue()
            }
            round
        }
        Executors.newVirtualThreadPerTaskExecutor().use { pool ->
            val previous = pool.submit<Int> { memo(1) }
            try {
                entered.await(5.seconds).shouldBeTrue()
                pool.submit { memo.clear() }.get(3.seconds)
                map[1].shouldBeNull()
                if (reload) pool.submit<Int> { memo(1) }.get(3.seconds) shouldBeEqualTo 2
            } finally {
                release.countDown()
            }
            previous.get(5.seconds) shouldBeEqualTo 1
            if (reload) map[1] shouldBeEqualTo 2 else map[1].shouldBeNull()
            memo(1) shouldBeEqualTo 2
            calls.get() shouldBeEqualTo 2
        }
    }

    @Test
    fun `평가가 실패해도 같은 키를 다시 계산할 수 있다`() {
        val error = IllegalArgumentException("evaluate")
        val calls = AtomicInteger()
        val memo = map.memoizer {
            if (calls.incrementAndGet() == 1) throw error
            42
        }
        assertFailsWith<IllegalArgumentException> { memo(1) } shouldBeSameInstanceAs error
        map[1].shouldBeNull()
        memo(1) shouldBeEqualTo 42
        memo(1) shouldBeEqualTo 42
        calls.get() shouldBeEqualTo 2
    }
}
