package io.bluetape4k.coroutines.support

import io.bluetape4k.assertions.shouldBeEqualTo
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.toList
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

class ChannelDebounceTimingTest {

    @Test
    fun `첫 값은 즉시 전달하고 마지막 수신부터 대기 시간을 다시 센다`() = runTest {
        val input = Channel<Int>(Channel.UNLIMITED)
        val output = input.debounce(100.milliseconds)
        input.send(1)
        testScheduler.runCurrent()
        output.tryReceive().getOrThrow() shouldBeEqualTo 1
        testScheduler.advanceTimeBy(30)
        input.send(2)
        testScheduler.advanceTimeBy(60)
        input.send(3)
        testScheduler.advanceTimeBy(99)
        output.tryReceive().isSuccess shouldBeEqualTo false
        testScheduler.advanceTimeBy(1)
        testScheduler.runCurrent()
        output.tryReceive().getOrThrow() shouldBeEqualTo 3
        input.send(4)
        testScheduler.runCurrent()
        output.tryReceive().getOrThrow() shouldBeEqualTo 4
        input.close()
        output.toList() shouldBeEqualTo emptyList()
    }

    @Test
    fun `정상 종료는 대기 중인 마지막 값만 즉시 전달한다`() = runTest {
        val input = Channel<Int>(3)
        listOf(1, 2, 3).forEach { input.send(it) }
        input.close()
        input.debounce(100.milliseconds).toList() shouldBeEqualTo listOf(1, 3)
        testScheduler.currentTime shouldBeEqualTo 0L
    }

    @Test
    fun `지연이 없으면 null을 포함한 모든 값을 순서대로 전달한다`() = runTest {
        val input = Channel<Int?>(3)
        listOf(1, null, 2).forEach { input.send(it) }
        input.close()
        input.debounce(Duration.ZERO).toList() shouldBeEqualTo listOf(1, null, 2)
        testScheduler.currentTime shouldBeEqualTo 0L
    }
}
