package io.bluetape4k.resilience4j.circuitbreaker

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEmpty
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeFalse
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.junit5.coroutines.runSuspendIO
import io.bluetape4k.logging.coroutines.KLoggingChannel
import io.github.resilience4j.circuitbreaker.CallNotPermittedException
import io.github.resilience4j.circuitbreaker.CircuitBreaker
import io.github.resilience4j.kotlin.circuitbreaker.circuitBreaker
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class FlowCircuitBreakerTest {

    companion object: KLoggingChannel()

    @Test
    fun `should collect successfully`() = runSuspendIO {
        val circuitBreaker = CircuitBreaker.ofDefaults("testName")
        val metrics = circuitBreaker.metrics
        metrics.numberOfBufferedCalls shouldBeEqualTo 0

        val results = mutableListOf<Int>()

        // When
        flow {
            repeat(3) {
                emit(it)
            }
        }
            .circuitBreaker(circuitBreaker)
            .toList(results)

        repeat(3) {
            results[it] shouldBeEqualTo it
        }

        metrics.numberOfBufferedCalls shouldBeEqualTo 1
        metrics.numberOfFailedCalls shouldBeEqualTo 0
        metrics.numberOfSuccessfulCalls shouldBeEqualTo 1
    }

    @Test
    fun `circuit breaker가 open 시에는 flow collect가 되지 않습니다`() = runSuspendIO {
        val circuitBreaker = CircuitBreaker.ofDefaults("testName")
        circuitBreaker.transitionToOpenState()
        val metrics = circuitBreaker.metrics
        metrics.numberOfBufferedCalls shouldBeEqualTo 0

        val results = mutableListOf<Int>()

        assertFailsWith<CallNotPermittedException> {
            flow {
                repeat(3) {
                    emit(it)
                }
            }
                .circuitBreaker(circuitBreaker)
                .toList(results)
        }

        results.shouldBeEmpty()

        metrics.numberOfBufferedCalls shouldBeEqualTo 0
        metrics.numberOfFailedCalls shouldBeEqualTo 0
        metrics.numberOfSuccessfulCalls shouldBeEqualTo 0
        metrics.numberOfNotPermittedCalls shouldBeEqualTo 1
    }

    @Test
    fun `circuit breaker가 open 시에는 flow는 시작하지 않습니다`() = runSuspendIO {
        var wasStarted = false
        val circuitBreaker = CircuitBreaker.ofDefaults("testName")
        circuitBreaker.transitionToOpenState()
        val metrics = circuitBreaker.metrics
        metrics.numberOfBufferedCalls shouldBeEqualTo 0

        val results = mutableListOf<Int>()

        assertFailsWith<CallNotPermittedException> {
            flow {
                wasStarted = true
                repeat(3) {
                    emit(it)
                }
            }
                .circuitBreaker(circuitBreaker)
                .toList(results)
        }

        wasStarted.shouldBeFalse()
        results.shouldBeEmpty()

        metrics.numberOfBufferedCalls shouldBeEqualTo 0
        metrics.numberOfFailedCalls shouldBeEqualTo 0
        metrics.numberOfSuccessfulCalls shouldBeEqualTo 0
        metrics.numberOfNotPermittedCalls shouldBeEqualTo 1
    }

    @Test
    fun `예외발생 시 기록에 남깁니다`() = runSuspendIO {
        val circuitBreaker = CircuitBreaker.ofDefaults("testName")
        val metrics = circuitBreaker.metrics
        metrics.numberOfBufferedCalls shouldBeEqualTo 0

        val results = mutableListOf<Int>()

        assertFailsWith<IllegalStateException> {
            flow {
                repeat(6) {
                    if (it == 4) error("failed")
                    emit(it)
                }
            }
                .circuitBreaker(circuitBreaker)
                .toList(results)
        }

        results.size shouldBeEqualTo 4

        metrics.numberOfBufferedCalls shouldBeEqualTo 1
        metrics.numberOfFailedCalls shouldBeEqualTo 1
        metrics.numberOfSuccessfulCalls shouldBeEqualTo 0
        metrics.numberOfNotPermittedCalls shouldBeEqualTo 0
    }

    @Test
    fun `Job 취소 시에는 fail로 기록하지 않습니다`() = runSuspendIO(timeout = 10.seconds) {
        val started = CompletableDeferred<Unit>()
        var flowCompleted = false
        val circuitBreaker = CircuitBreaker.ofDefaults("testName")
        val metrics = circuitBreaker.metrics
        metrics.numberOfBufferedCalls shouldBeEqualTo 0

        val job = launch(start = CoroutineStart.ATOMIC) {
            flow {
                started.complete(Unit)
                delay(5000L.milliseconds)
                emit(1)
                flowCompleted = true
            }
                .circuitBreaker(circuitBreaker)
                .first()
        }

        started.await()
        job.cancelAndJoin()

        job.isCompleted.shouldBeTrue()
        job.isCancelled.shouldBeTrue()
        flowCompleted.shouldBeFalse()

        metrics.numberOfBufferedCalls shouldBeEqualTo 0
        metrics.numberOfFailedCalls shouldBeEqualTo 0
        metrics.numberOfSuccessfulCalls shouldBeEqualTo 0
        metrics.numberOfNotPermittedCalls shouldBeEqualTo 0
    }

    @Test
    fun `Job 예외 취소 시에는 fail로 기록하지 않습니다`() = runSuspendIO(timeout = 10.seconds) {
        val parentJob = Job()
        val started = CompletableDeferred<Unit>()
        var flowCompleted = false
        val circuitBreaker = CircuitBreaker.ofDefaults("testName")
        val metrics = circuitBreaker.metrics
        metrics.numberOfBufferedCalls shouldBeEqualTo 0

        val parentScope = CoroutineScope(parentJob)
        val job = parentScope.async {
            launch(start = CoroutineStart.ATOMIC) {
                flow {
                    started.complete(Unit)
                    delay(5000L.milliseconds)
                    emit(1)
                    flowCompleted = true
                }
                    .circuitBreaker(circuitBreaker)
                    .first()
            }
            error("exceptional cancellation")
        }

        started.await()
        val failure = assertFailsWith<IllegalStateException> { job.await() }
        failure.message shouldBeEqualTo "exceptional cancellation"
        parentJob.join()

        job.isCompleted.shouldBeTrue()
        job.isCancelled.shouldBeTrue()
        flowCompleted.shouldBeFalse()

        metrics.numberOfBufferedCalls shouldBeEqualTo 0
        metrics.numberOfFailedCalls shouldBeEqualTo 0
        metrics.numberOfSuccessfulCalls shouldBeEqualTo 0
        metrics.numberOfNotPermittedCalls shouldBeEqualTo 0
    }
}
