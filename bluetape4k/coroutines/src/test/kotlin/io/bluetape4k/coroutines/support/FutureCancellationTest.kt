package io.bluetape4k.coroutines.support

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeNull
import io.bluetape4k.assertions.shouldBeTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Test
import java.util.concurrent.CompletableFuture
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

class FutureCancellationTest {

    private class RejectingFuture: CompletableFuture<Int>() {
        var attempts = 0
        override fun cancel(mayInterruptIfRunning: Boolean): Boolean {
            attempts++
            error("cancel failed")
        }
    }

    @Test
    fun `즉시 만료와 대기 중 만료는 취소 실패에 가려지지 않는다`() = runTest {
        for (timeout in listOf(Duration.ZERO, 10.milliseconds)) {
            val first = RejectingFuture()
            assertFailsWith<TimeoutCancellationException> { first.awaitUntil(timeout) }
            first.attempts shouldBeEqualTo 1
            val second = RejectingFuture()
            second.awaitUntilOrNull(timeout).shouldBeNull()
            second.attempts shouldBeEqualTo 1
        }
    }

    @Test
    fun `호출자 취소의 원인을 유지한다`() = runTest {
        for (nullable in listOf(false, true)) {
            val future = RejectingFuture()
            val job = async(start = CoroutineStart.UNDISPATCHED) {
                if (nullable) future.awaitUntilOrNull() else future.awaitUntil()
            }
            job.cancel(CancellationException("caller"))
            assertFailsWith<CancellationException> { job.await() }.message shouldBeEqualTo "caller"
            future.attempts shouldBeEqualTo 1
        }
    }

    @Test
    fun `첫 취소가 실패해도 나머지 미완료 작업을 취소한다`() = runTest {
        for (nullable in listOf(false, true)) {
            val first = RejectingFuture()
            val second = CompletableFuture<Int>()
            val futures = listOf(first, second)
            if (nullable) {
                futures.awaitAllUntilOrNull(Duration.ZERO).shouldBeNull()
            } else {
                assertFailsWith<TimeoutCancellationException> { futures.awaitAllUntil(Duration.ZERO) }
            }
            second.isCancelled.shouldBeTrue()
            first.attempts shouldBeEqualTo 1
        }
    }

    @Test
    fun `일괄 대기 도중 호출자를 취소해도 남은 작업을 정리한다`() = runTest {
        for (nullable in listOf(false, true)) {
            val first = RejectingFuture()
            val second = CompletableFuture<Int>()
            val futures = listOf(first, second)
            val job = async(start = CoroutineStart.UNDISPATCHED) {
                if (nullable) futures.awaitAllUntilOrNull() else futures.awaitAllUntil()
            }
            job.cancel(CancellationException("batch"))
            assertFailsWith<CancellationException> { job.await() }.message shouldBeEqualTo "batch"
            first.attempts shouldBeEqualTo 1
            second.isCancelled.shouldBeTrue()
        }
    }

    @Test
    fun `바깥 제한 시간의 만료는 null로 바꾸지 않는다`() = runTest {
        val future = RejectingFuture()
        assertFailsWith<TimeoutCancellationException> {
            withTimeout(10) { future.awaitUntilOrNull(100.milliseconds) }
        }
        future.attempts shouldBeEqualTo 1
    }

    @Test
    fun `정상 완료된 작업은 취소하지 않는다`() = runTest {
        val future = RejectingFuture()
        future.complete(42)
        future.awaitUntil() shouldBeEqualTo 42
        future.awaitUntilOrNull() shouldBeEqualTo 42
        val futures = listOf(future, CompletableFuture.completedFuture(1))
        futures.awaitAllUntil() shouldBeEqualTo listOf(42, 1)
        futures.awaitAllUntilOrNull() shouldBeEqualTo listOf(42, 1)
        future.attempts shouldBeEqualTo 0
    }
}
