package io.bluetape4k.coroutines.flow.extensions

import io.bluetape4k.assertions.coroutines.assertResult
import io.bluetape4k.logging.coroutines.KLoggingChannel
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.microseconds
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

class ReplayTest: AbstractFlowTest() {

    companion object: KLoggingChannel()

    @Test
    fun `replay one consumer`() = runTest {
        flowRangeOf(1, 5)
            .replay(5) { shared ->
                shared.filter { it % 2 == 0 }.log("even", log)
            }
            .assertResult(2, 4)
    }

    @Test
    fun `replay multiple consumers`() = runTest {
        flowRangeOf(1, 5)
            .replay(5) { shared ->
                merge(
                    shared.filter { it % 2 == 1 }.log("odd", log),
                    shared.filter { it % 2 == 0 }.log("even", log)
                )
            }
            .assertResult(1, 3, 5, 2, 4)
    }

    @Test
    fun `replay size bound`() = runTest {
        flowRangeOf(1, 5)
            .replay(2) { shared ->
                shared
                    .log("filter")                          // 1,2,3,4,5
                    .filter { it % 2 == 0 }                       // 2, 4
                    .concatWith(shared.log("replay 2"))     // 4, 5 (replay : 마지막 2개)
            }
            .assertResult(2, 4, 4, 5)    // filters: 2, 4   || concatWith : 4, 5
    }

    @Test
    fun `replay time bound`() = runTest {
        val timeout = 1.minutes

        flowRangeOf(1, 5)
            .onEach { delay(100.milliseconds) }
            .replay(timeout) { shared ->
                shared
                    .log("filter")  // 1,2,3,4,5
                    .filter { it % 2 == 0 }              // 2, 4
                    .concatWith(shared.log("replay timeout[$timeout]"))  // 1,2,3,4,5 (replay : timeout 만)
            }
            .assertResult(2, 4, 1, 2, 3, 4, 5) // filters : 2, 4 || concatWith : 1,2,3,4,5
    }

    @Test
    fun `replay size and time bound`() = runTest {
        val timeout = 1.minutes

        flowRangeOf(1, 5)
            .replay(2, timeout) { shared ->
                shared
                    .log("filter")  // 1,2,3,4,5
                    .filter { it % 2 == 0 }              // 2, 4
                    .concatWith(shared.log("replay 2"))  // 4, 5 (replay : 마지막 2개)
            }
            .assertResult(2, 4, 4, 5)    // filters: 2, 4   || concatWith : 4, 5
    }

    @Test
    fun `replay size and time and custom time source bound`() = runTest {
        val timeout = 1.minutes
        val timeSource: (TimeUnit) -> Long = { it.convert(System.currentTimeMillis(), TimeUnit.MILLISECONDS) }

        flowRangeOf(1, 5)
            .replay(2, timeout, timeSource) { shared ->
                shared
                    .log("filter")
                    .filter { it % 2 == 0 }                  // 2, 4
                    .concatWith(shared.log("replay 2"))  // 4, 5 (replay : 마지막 2개)
            }
            .assertResult(2, 4, 4, 5)    // filters: 2, 4   || concatWith : 4, 5
    }

    @Test
    fun `고정 시계에서 0만 즉시 만료하고 매우 큰 시간도 보존한다`() = runTest {
        for (timeout in listOf(Duration.ZERO, 500.microseconds, 1.milliseconds, 500_000.days, Duration.INFINITE)) {
            val shared = flowOf(1, 2).replay(3, timeout, { unit ->
                check(unit == TimeUnit.NANOSECONDS)
                Long.MIN_VALUE
            }) { it.concatWith(it) }
            if (timeout == Duration.ZERO) shared.assertResult(1, 2)
            else shared.assertResult(1, 2, 1, 2)
        }
    }

    @Test
    fun `보존 시간 직전까지 유지하고 경계에서 만료한다`() = runTest {
        for (timeout in listOf(500.microseconds, 1.milliseconds)) {
            var now = 0L
            flow {
                emit(1)
                now = timeout.inWholeNanoseconds - 1
                emit(2)
                now++
                emit(3)
            }.replay(3, timeout, { now }) { it.concatWith(it) }
                .assertResult(1, 2, 3, 2, 3)
        }
    }
}
