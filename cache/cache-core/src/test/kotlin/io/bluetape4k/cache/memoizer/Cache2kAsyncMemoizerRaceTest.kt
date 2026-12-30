package io.bluetape4k.cache.memoizer

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeFalse
import io.bluetape4k.assertions.shouldBeInstanceOf
import io.bluetape4k.assertions.shouldBeSameInstanceAs
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.cache.cache2k.cache2k
import io.bluetape4k.cache.memoizer.cache2k.Cache2kAsyncMemoizer
import org.cache2k.CacheClosedException
import org.junit.jupiter.api.Test
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit

class Cache2kAsyncMemoizerRaceTest {

    @Test
    fun `clear 전 계산이 완료돼도 새 계산과 캐시에 영향을 주지 않는다`() {
        cache2k<Int, Int> { name("async-clear-race") }.build().use { cache ->
            val old = CompletableFuture<Int>()
            val fresh = CompletableFuture<Int>()
            var calls = 0
            val memo = Cache2kAsyncMemoizer(cache) { if (++calls == 1) old else fresh }

            val first = memo(1)
            memo.clear()
            val next = memo(1)
            old.complete(10)

            first.get(5, TimeUnit.SECONDS) shouldBeEqualTo 10
            cache.containsKey(1).shouldBeFalse()
            memo(1) shouldBeSameInstanceAs next
            calls shouldBeEqualTo 2
            fresh.complete(20)
            next.get(5, TimeUnit.SECONDS) shouldBeEqualTo 20
            cache[1] shouldBeEqualTo 20
        }
    }

    @Test
    fun `이전 계산 취소가 clear 후 등록한 계산을 제거하지 않는다`() {
        cache2k<Int, Int> { name("async-cancel-race") }.build().use { cache ->
            val old = CompletableFuture<Int>()
            val fresh = CompletableFuture<Int>()
            var calls = 0
            val memo = Cache2kAsyncMemoizer(cache) { if (++calls == 1) old else fresh }
            val first = memo(1)
            memo.clear()
            val next = memo(1)
            old.cancel(false)

            first.isCancelled.shouldBeTrue()
            memo(1) shouldBeSameInstanceAs next
            calls shouldBeEqualTo 2
            fresh.complete(20)
            next.get(5, TimeUnit.SECONDS) shouldBeEqualTo 20
        }
    }

    @Test
    fun `평가 중 닫힌 Cache2k의 저장 실패로 대기자를 완료한다`() {
        cache2k<Int, Int> { name("async-closed-cache") }.build().use { cache ->
            val source = CompletableFuture<Int>()
            val memo = Cache2kAsyncMemoizer(cache) { source }
            val first = memo(1)
            val waiting = memo(1)
            waiting shouldBeSameInstanceAs first
            cache.close()
            source.complete(10)

            listOf(first, waiting).forEach { result ->
                val error = assertFailsWith<ExecutionException> { result.get(5, TimeUnit.SECONDS) }
                error.cause.shouldBeInstanceOf<CacheClosedException>()
            }
        }
    }
}
