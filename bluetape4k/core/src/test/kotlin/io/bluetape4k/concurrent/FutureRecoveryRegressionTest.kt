package io.bluetape4k.concurrent

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeInstanceOf
import io.bluetape4k.assertions.shouldBeSameInstanceAs
import io.bluetape4k.assertions.shouldBeTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.CancellationException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executor
import java.util.concurrent.RejectedExecutionException
import kotlin.time.Duration.Companion.seconds

class FutureRecoveryRegressionTest {

    private val original = IllegalStateException("original")
    private val failed = CompletableFuture.failedFuture<Int>(original)

    private fun CompletableFuture<Int>.shouldFailWithCause(expected: Throwable) {
        assertFailsWith<ExecutionException> { get(2.seconds) }.cause shouldBeSameInstanceAs expected
    }

    @Test
    fun `복구 함수가 직접 던진 예외로 완료한다`() {
        val failure = IllegalArgumentException("recovery")
        failed.recoverWith(DirectExecutor) { throw failure }.shouldFailWithCause(failure)
        failed.fallbackTo(DirectExecutor) { throw failure }.shouldFailWithCause(failure)
    }

    @Test
    fun `복구 실행과 결과 전달 중 어느 단계가 거부돼도 원인을 전달한다`() {
        for (accepted in 0..1) {
            val failure = RejectedExecutionException()
            var submissions = 0
            val executor = Executor {
                if (submissions++ == accepted) throw failure
                it.run()
            }
            failed.recoverWith(executor) { completableFutureOf(42) }.shouldFailWithCause(failure)
        }
    }

    @Test
    fun `원본 성공은 그대로 전달하고 실패만 복구한다`() {
        val success = completableFutureOf(1)
        success.recoverWith(DirectExecutor) { error("unexpected") }.get(2.seconds) shouldBeEqualTo 1
        failed.recoverWith(DirectExecutor) {
            it shouldBeSameInstanceAs original
            completableFutureOf(42)
        }.get(2.seconds) shouldBeEqualTo 42
        val failure = IllegalArgumentException("fallback")
        failed.fallbackTo(DirectExecutor) { CompletableFuture.failedFuture(failure) }.shouldFailWithCause(failure)
    }

    @Test
    fun `원본 취소는 복구할 수 있고 복구 Future의 취소는 전달한다`() {
        val source = CompletableFuture<Int>()
        val result = source.recoverWith(DirectExecutor) {
            it.shouldBeInstanceOf<CancellationException>()
            completableFutureOf(42)
        }
        source.cancel(false)
        result.get(2.seconds) shouldBeEqualTo 42

        val recovery = CompletableFuture<Int>()
        val fallback = failed.fallbackTo(DirectExecutor) { recovery }
        recovery.cancel(false)
        assertFailsWith<CancellationException> { fallback.get(2.seconds) }
        fallback.isCancelled.shouldBeTrue()
    }
}
