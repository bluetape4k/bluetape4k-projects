package io.bluetape4k.concurrent

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeInstanceOf
import io.bluetape4k.assertions.shouldBeTrue
import org.junit.jupiter.api.Test
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.time.Duration.Companion.milliseconds

class FutureWithTimeoutTest {

    @Test
    fun `각 오버로드가 시간 초과 시 실행 중인 작업에 인터럽트를 요청한다`() {
        verifyTimeout { block -> futureWithTimeout(500L, block) }
        verifyTimeout { block -> futureWithTimeout(500.milliseconds, block) }
        verifyTimeout { block -> futureWithTimeout(Duration.ofMillis(500), block) }
    }

    private fun verifyTimeout(start: (() -> Int) -> CompletableFuture<Int>) {
        val started = CountDownLatch(1)
        val interrupted = CountDownLatch(1)
        val release = CountDownLatch(1)
        val finished = CountDownLatch(1)
        // 실제 가상 스레드에서 인터럽트를 무시하고 늦게 반환하는 작업을 재현한다.
        val result = start {
            started.countDown()
            try {
                release.await(5, TimeUnit.SECONDS)
            } catch (_: InterruptedException) {
                interrupted.countDown()
                release.await(5, TimeUnit.SECONDS)
            } finally {
                finished.countDown()
            }
            42
        }
        try {
            started.await(2, TimeUnit.SECONDS).shouldBeTrue()
            result.assertTimedOut()
            interrupted.await(2, TimeUnit.SECONDS).shouldBeTrue()
        } finally {
            release.countDown()
        }
        finished.await(2, TimeUnit.SECONDS).shouldBeTrue()
        result.assertTimedOut()
    }

    private fun CompletableFuture<Int>.assertTimedOut() {
        assertFailsWith<ExecutionException> { get(2, TimeUnit.SECONDS) }
            .cause.shouldBeInstanceOf<TimeoutException>()
    }

    @Test
    fun `먼저 완료한 작업의 값과 예외를 유지한다`() {
        futureWithTimeout { 42 }.get(2, TimeUnit.SECONDS) shouldBeEqualTo 42
        val failure = IllegalStateException("작업 실패")
        val failed = futureWithTimeout<Int> { throw failure }
        assertFailsWith<ExecutionException> { failed.get(2, TimeUnit.SECONDS) }.cause shouldBeEqualTo failure
    }
}
