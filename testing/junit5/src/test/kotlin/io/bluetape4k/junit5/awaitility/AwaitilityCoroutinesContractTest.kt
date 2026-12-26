package io.bluetape4k.junit5.awaitility

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeGreaterOrEqualTo
import io.bluetape4k.assertions.shouldBeSameInstanceAs
import io.bluetape4k.assertions.shouldContain
import io.bluetape4k.junit5.coroutines.runSuspendIO
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.withTimeout
import org.awaitility.core.ConditionTimeoutException
import org.awaitility.core.TerminalFailureException
import org.awaitility.kotlin.await
import org.awaitility.pollinterval.PollInterval
import org.junit.jupiter.api.Test
import java.time.Duration
import java.util.concurrent.Callable
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.time.Duration.Companion.milliseconds

class AwaitilityCoroutinesContractTest {

    @Test
    fun `untilSuspending preserves atLeast contract`() = runSuspendIO {
        val exception = assertFailsWith<ConditionTimeoutException> {
            await
                .atLeast(Duration.ofMillis(150))
                .atMost(Duration.ofMillis(500))
                .pollDelay(Duration.ZERO)
                .untilSuspending { true }
        }

        exception.message shouldContain "earlier than expected minimum timeout"
    }

    @Test
    fun `untilSuspending preserves during contract`() = runSuspendIO {
        val startedAt = System.nanoTime()
        await
            .during(Duration.ofMillis(150))
            .atMost(Duration.ofMillis(500))
            .pollDelay(Duration.ZERO)
            .pollInterval(Duration.ofMillis(20))
            .untilSuspending {
                (System.nanoTime() - startedAt).toDurationMillis() >= 100
            }

        val elapsedMillis = (System.nanoTime() - startedAt).toDurationMillis()
        elapsedMillis shouldBeGreaterOrEqualTo 220
    }

    @Test
    fun `untilSuspending includes initial poll delay in atMost deadline`() = runSuspendIO {
        assertFailsWith<ConditionTimeoutException> {
            await
                .atMost(Duration.ofMillis(100))
                .pollDelay(Duration.ofMillis(500))
                .untilSuspending { true }
        }
    }

    @Test
    fun `untilSuspending evaluates atLeast after initial poll delay`() = runSuspendIO {
        await
            .atLeast(Duration.ofMillis(50))
            .atMost(Duration.ofMillis(300))
            .pollDelay(Duration.ofMillis(100))
            .untilSuspending { true }
    }

    @Test
    fun `untilSuspending preserves failFast contract`() = runSuspendIO {
        assertFailsWith<TerminalFailureException> {
            await
                .atMost(Duration.ofMillis(500))
                .pollDelay(Duration.ZERO)
                .failFast(Callable { true })
                .untilSuspending { false }
        }
    }

    @Test
    fun `untilSuspending derives fixed poll delay when it is not explicit`() = runSuspendIO {
        val firstPollAt = AtomicLong()
        val startedAt = System.nanoTime()

        await
            .atMost(Duration.ofMillis(500))
            .pollInterval(Duration.ofMillis(80))
            .untilSuspending {
                firstPollAt.compareAndSet(0, System.nanoTime())
                true
            }

        val elapsedMillis = (firstPollAt.get() - startedAt).toDurationMillis()
        elapsedMillis shouldBeGreaterOrEqualTo 60
    }

    @Test
    fun `untilSuspending preserves ignored exception behavior`() = runSuspendIO {
        val attempts = AtomicInteger()

        await
            .atMost(Duration.ofMillis(500))
            .pollDelay(Duration.ZERO)
            .pollInterval(Duration.ofMillis(10))
            .ignoreExceptionsInstanceOf(IllegalStateException::class.java)
            .untilSuspending {
                if (attempts.incrementAndGet() < 3) {
                    throw IllegalStateException("retry")
                }
                true
            }

        attempts.get() shouldBeGreaterOrEqualTo 3
    }

    @Test
    fun `untilSuspending applies ignored exception behavior to condition timeout exceptions`() = runSuspendIO {
        val attempts = AtomicInteger()

        await
            .atMost(Duration.ofMillis(500))
            .pollDelay(Duration.ZERO)
            .pollInterval(Duration.ofMillis(10))
            .ignoreExceptionsInstanceOf(ConditionTimeoutException::class.java)
            .untilSuspending {
                if (attempts.incrementAndGet() == 1) {
                    throw ConditionTimeoutException("retry")
                }
                true
            }

        attempts.get() shouldBeGreaterOrEqualTo 2
    }

    @Test
    fun `untilSuspending propagates outer cancellation`() = runSuspendIO {
        assertFailsWith<TimeoutCancellationException> {
            withTimeout(50.milliseconds) {
                await
                    .atMost(Duration.ofSeconds(1))
                    .pollDelay(Duration.ZERO)
                    .untilSuspending {
                        delay(500.milliseconds)
                        false
                    }
            }
        }
    }

    @Test
    fun `지연 없는 조건 재시도는 같은 대기 작업에서 실행한다`() = runSuspendIO {
        var firstJob: Job? = null
        var attempts = 0

        await.pollDelay(Duration.ZERO).pollInterval(Duration.ZERO).untilSuspending {
            val job = currentCoroutineContext().job
            if (firstJob == null) firstJob = job
            job shouldBeSameInstanceAs checkNotNull(firstJob)
            ++attempts == 100
        }

        attempts shouldBeEqualTo 100
    }

    @Test
    fun `가변 간격에 직전 간격을 전달하고 false 이후 during을 다시 시작한다`() = runSuspendIO {
        val intervals = mutableListOf<Pair<Int, Duration>>()
        var attempts = 0
        val interval = PollInterval { count, previous ->
            intervals += count to previous
            Duration.ofMillis(if (count == 1 || count >= 3) 80L else 1L)
        }

        await.during(Duration.ofMillis(50))
            .atMost(Duration.ofSeconds(2))
            .pollDelay(Duration.ZERO)
            .pollInterval(interval)
            .untilSuspending { ++attempts != 2 }

        attempts shouldBeEqualTo 4
        intervals shouldBeEqualTo listOf(1 to Duration.ZERO, 2 to Duration.ofMillis(80), 3 to Duration.ofMillis(1))
    }

    @Test
    fun `재시도 중 대기가 만료되면 진행 중인 평가를 정리하고 마지막 무시한 예외를 보존한다`() = runSuspendIO {
        val ignored = IllegalStateException("retry")
        var attempts = 0
        var cleanedUp = false

        val timeout = assertFailsWith<ConditionTimeoutException> {
            await.atMost(Duration.ofMillis(300))
                .pollDelay(Duration.ZERO)
                .pollInterval(Duration.ZERO)
                .ignoreExceptionsInstanceOf(IllegalStateException::class.java)
                .untilSuspending {
                    if (++attempts == 1) throw ignored
                    try {
                        awaitCancellation()
                    } finally {
                        cleanedUp = true
                    }
                }
        }

        attempts shouldBeEqualTo 2
        cleanedUp shouldBeEqualTo true
        generateSequence<Throwable>(timeout) { it.cause }.last() shouldBeSameInstanceAs ignored
    }

    private fun Long.toDurationMillis(): Long = this / 1_000_000
}
