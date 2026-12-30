package io.bluetape4k.cache.memoizer.inmemory

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeFalse
import io.bluetape4k.assertions.shouldBeInstanceOf
import io.bluetape4k.assertions.shouldBeSameInstanceAs
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.assertions.shouldNotBeSameInstanceAs
import io.bluetape4k.concurrent.get
import org.junit.jupiter.api.Test
import java.util.concurrent.CancellationException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import kotlin.time.Duration.Companion.seconds

class InMemoryCancellationTest {

    @Test
    fun `한 호출자의 취소가 같은 계산의 다른 호출자에게 전파되지 않는다`() {
        val source = CompletableFuture<Int>()
        var calls = 0
        val memo = InMemoryAsyncMemoizer<Int, Int> {
            calls++
            source
        }
        val first = memo(1)
        val second = memo(1)
        first.cancel(true).shouldBeTrue()
        second.isCancelled.shouldBeFalse()
        source.isCancelled.shouldBeFalse()
        val third = memo(1)
        third shouldNotBeSameInstanceAs second
        source.complete(42)
        second.get(2.seconds) shouldBeEqualTo 42
        third.get(2.seconds) shouldBeEqualTo 42
        memo(1).get(2.seconds) shouldBeEqualTo 42
        calls shouldBeEqualTo 1
    }

    @Test
    fun `원본 계산이 취소되거나 실패하면 대기자가 원인을 받고 재시도할 수 있다`() {
        val cancelled = CompletableFuture<Int>()
        val failed = CompletableFuture<Int>()
        val sources = listOf(cancelled, failed, CompletableFuture.completedFuture(99)).iterator()
        val memo = InMemoryAsyncMemoizer<Int, Int> { sources.next() }
        val waiting = listOf(memo(1), memo(1))
        cancelled.cancel(false)
        waiting.forEach { future ->
            val error = assertFailsWith<ExecutionException> { future.get(2.seconds) }
            error.cause.shouldBeInstanceOf<CancellationException>()
        }

        val retry = memo(1)
        val cause = IllegalStateException("failed")
        failed.completeExceptionally(cause)
        assertFailsWith<ExecutionException> { retry.get(2.seconds) }.cause shouldBeSameInstanceAs cause
        memo(1).get(2.seconds) shouldBeEqualTo 99
    }

    @Test
    fun `대기자를 취소하고 clear한 뒤 이전 계산이 새 계산을 덮지 않는다`() {
        val old = CompletableFuture<Int>()
        val current = CompletableFuture<Int>()
        val sources = listOf(old, current).iterator()
        val memo = InMemoryAsyncMemoizer<Int, Int> { sources.next() }
        val first = memo(1)
        memo(1).cancel(false).shouldBeTrue()
        memo.clear()
        val next = memo(1)
        current.complete(99)
        next.get(2.seconds) shouldBeEqualTo 99
        old.complete(42)
        first.get(2.seconds) shouldBeEqualTo 42
        memo(1).get(2.seconds) shouldBeEqualTo 99
    }
}
