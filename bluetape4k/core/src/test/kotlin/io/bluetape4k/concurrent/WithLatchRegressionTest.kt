package io.bluetape4k.concurrent

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeSameInstanceAs
import io.bluetape4k.assertions.shouldBeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeoutException
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toJavaDuration

@Timeout(value = 5, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class WithLatchRegressionTest {

    @Test
    fun `래치를 열기 전에 실패하면 원래 예외를 전달한다`() {
        val failure = IllegalStateException("operation")
        assertFailsWith<ExecutionException> {
            withLatch<Int> { throw failure }
        }.cause shouldBeSameInstanceAs failure
    }

    @Test
    fun `제한 시간이 있어도 작업 실패가 먼저 전달된다`() {
        val failure = IllegalArgumentException("operation")
        assertFailsWith<ExecutionException> {
            withLatch<Int>(timeout = 1.seconds) { throw failure }
        }.cause shouldBeSameInstanceAs failure
        assertFailsWith<ExecutionException> {
            withLatch<Int>(timeout = 1.seconds.toJavaDuration()) { throw failure }
        }.cause shouldBeSameInstanceAs failure
    }

    @Test
    fun `래치를 먼저 열어도 Kotlin 제한 시간 안에 작업이 끝나야 한다`() {
        verifyEarlyOpening { operation -> withLatch(timeout = 200.milliseconds, operation = operation) }
    }

    @Test
    fun `래치를 먼저 열어도 Java 제한 시간 안에 작업이 끝나야 한다`() {
        verifyEarlyOpening { operation ->
            withLatch(timeout = 200.milliseconds.toJavaDuration(), operation = operation)
        }
    }

    private fun verifyEarlyOpening(run: (CountDownLatch.() -> Unit) -> Unit) {
        val opened = CountDownLatch(1)
        val release = CountDownLatch(1)
        try {
            assertFailsWith<TimeoutException> {
                run {
                    countDown()
                    opened.countDown()
                    release.await(2.seconds)
                }
            }
            opened.count shouldBeEqualTo 0L
        } finally {
            release.countDown()
        }
    }

    @Test
    fun `결과가 먼저 준비돼도 개방되지 않은 래치를 기다린다`() {
        assertFailsWith<TimeoutException> { withLatch(timeout = 200.milliseconds) { 42 } }
        withLatch(timeout = 2.seconds.toJavaDuration()) {
            countDown()
            42
        } shouldBeEqualTo 42
    }

    @Test
    fun `호출자 인터럽트를 전파한다`() {
        val caller = Thread.currentThread()
        val started = CountDownLatch(1)
        assertFailsWith<InterruptedException> {
            withLatch {
                started.countDown()
                caller.interrupt()
            }
        }
        started.await(1.seconds).shouldBeTrue()
    }
}
