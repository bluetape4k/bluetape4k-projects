package io.bluetape4k.coroutines.flow.extensions

import io.bluetape4k.assertions.coroutines.assertResult
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeFalse
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.logging.coroutines.KLoggingChannel
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.single
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration.Companion.microseconds
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class DelayTest: AbstractFlowTest() {

    companion object: KLoggingChannel()

    @Test
    fun `밀리초 미만 양수도 방출 전에 중단한다`() = runTest {
        val duration = 500.microseconds
        val flows = listOf(
            delayedFlow(duration), flowOfDelay(duration), flowWithDelay(duration),
            delayedFlow(42L, duration), flowWithDelay(42L, duration),
        )
        val results = flows.map { async(start = CoroutineStart.UNDISPATCHED) { it.single() } }
        results.forEach { it.isCompleted.shouldBeFalse() }
        results.map { it.await() } shouldBeEqualTo listOf(0L, 0L, 0L, 42L, 42L)
        testScheduler.currentTime shouldBeEqualTo 1L
    }

    @Test
    fun `양수가 아닌 지연은 즉시 값을 전달한다`() = runTest {
        for (duration in listOf(0.microseconds, (-500).microseconds)) {
            val result = async(start = CoroutineStart.UNDISPATCHED) { delayedFlow(42, duration).single() }
            result.isCompleted.shouldBeTrue()
            result.await() shouldBeEqualTo 42
            delayedFlow(duration).single() shouldBeEqualTo 0L
        }
        testScheduler.currentTime shouldBeEqualTo 0L
    }

    @Test
    fun `밀리초 미만 지연 중 취소하면 값을 보내지 않는다`() = runTest {
        var emitted = false
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            delayedFlow(500.microseconds).collect { emitted = true }
        }
        job.cancelAndJoin()
        emitted.shouldBeFalse()
    }

    @Test
    fun `delayed flow`() = runTest {
        delayedFlow(1, 1.seconds)
            .assertResult(1)

        delayedFlow(2, 1_000L)
            .assertResult(2)
    }

    @Test
    fun `delayed flow with milliseconds`() = runTest {
        val emitted = AtomicBoolean(false)

        launch {
            delayedFlow(1, 2_000)
                .collect {
                    it shouldBeEqualTo 1
                    emitted.compareAndSet(false, true)
                }
        }

        runCurrent()
        emitted.get().shouldBeFalse()

        advanceTimeBy(1_000.milliseconds)
        emitted.get().shouldBeFalse()

        advanceTimeBy(1_100.milliseconds)
        emitted.get().shouldBeTrue()
    }

    @Test
    fun `delayed flow with kotlin duration`() = runTest {
        val emitted = AtomicBoolean(false)

        launch {
            delayedFlow(1, 2.seconds)
                .collect {
                    it shouldBeEqualTo 1
                    emitted.compareAndSet(false, true)
                }
        }

        runCurrent()
        emitted.get().shouldBeFalse()

        advanceTimeBy(1_000.milliseconds)
        emitted.get().shouldBeFalse()

        advanceTimeBy(1_100.milliseconds)
        emitted.get().shouldBeTrue()
    }
}
