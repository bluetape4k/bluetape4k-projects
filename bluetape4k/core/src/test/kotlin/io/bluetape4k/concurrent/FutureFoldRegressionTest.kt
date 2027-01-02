package io.bluetape4k.concurrent

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeFalse
import io.bluetape4k.assertions.shouldBeSameInstanceAs
import org.junit.jupiter.api.Test
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import kotlin.time.Duration.Companion.seconds

class FutureFoldRegressionTest {

    @Test
    fun `대기 중인 집계를 취소하면 다음 입력을 읽지 않는다`() {
        val first = CompletableFuture<Int>()
        val iterator = listOf(first, completableFutureOf(2)).iterator()
        var operations = 0
        val result = FutureUtils.fold(iterator, 0, DirectExecutor) { acc, value ->
            operations++
            acc + value
        }

        result.cancel(false)
        first.complete(1)

        operations shouldBeEqualTo 0
        iterator.next().get(5.seconds) shouldBeEqualTo 2
    }

    @Test
    fun `fold handles many already completed futures without overflowing the stack`() {
        val futures = List(10_000) { CompletableFuture.completedFuture(1) }

        FutureUtils.fold(futures, 0, DirectExecutor) { acc, value -> acc + value }
            .get(5.seconds) shouldBeEqualTo 10_000
    }

    @Test
    fun `reduce handles many already completed futures without overflowing the stack`() {
        val futures = List(10_000) { CompletableFuture.completedFuture(1) }

        FutureUtils.reduce(futures, DirectExecutor) { acc, value -> acc + value }
            .get(5.seconds) shouldBeEqualTo 10_000
    }

    @Test
    fun `fold preserves order and invokes the operation once per value`() {
        var operations = 0

        val result = FutureUtils.fold(
            listOf(1, 2, 3).map { CompletableFuture.completedFuture(it) },
            0,
            DirectExecutor,
        ) { acc, value ->
            operations++
            acc * 10 + value
        }.get(5.seconds)

        result shouldBeEqualTo 123
        operations shouldBeEqualTo 3
    }

    @Test
    fun `fold preserves lazy iterator consumption until each future completes`() {
        val first = CompletableFuture<Int>()
        val second = CompletableFuture.completedFuture(2)
        var consumed = 0
        val iterator = sequence {
            consumed++
            yield(first)
            consumed++
            yield(second)
        }.iterator()

        val result = FutureUtils.fold(iterator, 0, DirectExecutor) { acc, value -> acc + value }

        consumed shouldBeEqualTo 1
        result.isDone.shouldBeFalse()
        first.complete(1)
        result.get(5.seconds) shouldBeEqualTo 3
        consumed shouldBeEqualTo 2
    }

    @Test
    fun `fold returns the initial value for an empty iterator`() {
        FutureUtils.fold(emptyList<CompletableFuture<Int>>().iterator(), 7, DirectExecutor, Int::plus)
            .get(5.seconds) shouldBeEqualTo 7
    }

    @Test
    fun `fold propagates an intermediate failure without consuming later futures`() {
        val failure = IllegalStateException("boom")
        val failed = CompletableFuture.failedFuture<Int>(failure)
        var consumed = 0
        val iterator = sequence {
            consumed++
            yield(CompletableFuture.completedFuture(1))
            consumed++
            yield(failed)
            consumed++
            yield(CompletableFuture.completedFuture(3))
        }.iterator()

        val result = FutureUtils.fold(iterator, 0, DirectExecutor) { acc, value -> acc + value }

        val thrown = assertFailsWith<ExecutionException> { result.get(5.seconds) }
        thrown.cause shouldBeSameInstanceAs failure
        consumed shouldBeEqualTo 2
    }

    @Test
    fun `fold works with an asynchronous executor and mixed completion order`() {
        Executors.newSingleThreadExecutor().use { executor ->
            val first = CompletableFuture<Int>()
            val second = CompletableFuture.completedFuture(2)
            val inputs = listOf(first, second)
            val result = FutureUtils.fold(inputs, 0, executor) { acc, value -> acc * 10 + value }
            var operations = 0
            val reduced = FutureUtils.reduce(inputs, executor) { acc, value ->
                operations++
                acc * 10 + value
            }

            result.isDone.shouldBeFalse()
            first.complete(1)
            result.get(5.seconds) shouldBeEqualTo 12
            reduced.get(5.seconds) shouldBeEqualTo 12
            operations shouldBeEqualTo 1
        }
    }

    @Test
    fun `reduce rejects an empty iterator`() {
        assertFailsWith<UnsupportedOperationException> {
            FutureUtils.reduce(emptyList<CompletableFuture<Int>>().iterator(), DirectExecutor, Int::plus)
        }
    }
}
