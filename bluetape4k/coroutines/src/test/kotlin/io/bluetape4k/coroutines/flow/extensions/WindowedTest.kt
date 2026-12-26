package io.bluetape4k.coroutines.flow.extensions

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeSameInstanceAs
import io.bluetape4k.assertions.shouldBeLessOrEqualTo
import io.bluetape4k.assertions.shouldHaveSize
import io.bluetape4k.logging.coroutines.KLoggingChannel
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import java.util.concurrent.atomic.AtomicInteger

class WindowedTest: AbstractFlowTest() {

    companion object: KLoggingChannel()

    @Test
    fun `stored lists and deferred flows retain each window including nulls`() = runTest {
        val values = listOf(1, null, 3, 4, null, 6, 7)
        for (count in 0..values.size) {
            val input = values.take(count)
            for (step in 1..3) {
                for (partial in listOf(false, true)) {
                    val expected = input.windowed(3, step, partial)
                    val lists = input.asFlow().windowed(3, step, partial).toList()
                    val flows = input.asFlow().windowedFlow(3, step, partial).toList()
                    lists shouldBeEqualTo expected
                    flows.map { it.toList() } shouldBeEqualTo expected
                }
            }
        }
    }

    @Test
    fun `a short input only emits the requested partial windows`() = runTest {
        val input = listOf(1, 2, 3).asFlow()
        val expected = listOf(listOf(1, 2, 3), listOf(2, 3), listOf(3))
        input.windowed(1_000_000, partialWindow = true).toList() shouldBeEqualTo expected
        input.windowed(1_000_000).toList() shouldHaveSize 0
    }

    @Test
    fun `windows grow beyond the initial capacity and preserve overlap`() = runTest {
        val input = (1..2051).toList()
        val windows = input.asFlow().windowed(1025, 1024, partialWindow = true).toList()
        windows shouldBeEqualTo input.windowed(1025, 1024, partialWindows = true)
    }

    @Test
    fun `first stops upstream as soon as a full window is emitted`() = runTest {
        var collected = 0
        val source = (1..10).asFlow().onEach { collected++ }
        source.windowed(3, partialWindow = true).first() shouldBeEqualTo listOf(1, 2, 3)
        collected shouldBeEqualTo 3
    }

    @Test
    fun `upstream failure does not flush partial windows`() = runTest {
        val failure = IllegalStateException("upstream")
        val source = flow {
            emit(1)
            emit(2)
            throw failure
        }
        val emitted = mutableListOf<List<Int>>()
        assertFailsWith<IllegalStateException> {
            source.windowed(2, partialWindow = true).toList(emitted)
        } shouldBeSameInstanceAs failure
        emitted shouldBeEqualTo listOf(listOf(1, 2))
    }

    @Nested
    inner class Windowed {

        @Test
        fun `windowed flow`() = runTest {
            val windowedCount = AtomicInteger(0)
            val windowedSize = 5
            val windowedStep = 1

            val windowed = flowRangeOf(1, 20).log("source")
                .windowed(windowedSize, windowedStep).log("windowed")
                .onEach { windowed ->
                    windowed.size shouldBeLessOrEqualTo windowedSize
                    windowedCount.incrementAndGet()
                }
                .toList()

            windowedCount.get() shouldBeEqualTo 16
            windowed shouldHaveSize 16
            windowed.first() shouldBeEqualTo listOf(1, 2, 3, 4, 5)
            windowed.last() shouldBeEqualTo listOf(16, 17, 18, 19, 20)
        }

        @Test
        fun `windowed flow with remaining`() = runTest {
            val windowedCounter = AtomicInteger(0)
            val windowedSize = 5
            val windowedStep = 1

            val windowed = flowRangeOf(1, 20).log("source")
                .windowed(windowedSize, windowedStep, true).log("windowed")
                .onEach { windowed ->
                    windowed.size shouldBeLessOrEqualTo windowedSize
                    windowedCounter.incrementAndGet()
                }
                .toList()

            windowedCounter.get() shouldBeEqualTo 20
            windowed shouldHaveSize 20
            windowed.first() shouldBeEqualTo listOf(1, 2, 3, 4, 5)
            windowed.last() shouldBeEqualTo listOf(20)
        }

        @Test
        fun `windowed flow no duplicated`() = runTest {
            val windowedCounter = AtomicInteger(0)
            val windowedSize = 5
            val windowedStep = 5

            val windowed = flowRangeOf(1, 20).log("source")
                .windowed(windowedSize, windowedStep).log("windowed")
                .onEach { windowed ->
                    windowed.size shouldBeEqualTo windowedSize
                    windowedCounter.incrementAndGet()
                }
                .toList()

            windowedCounter.get() shouldBeEqualTo 4
            windowed shouldHaveSize 4
            windowed.first() shouldBeEqualTo listOf(1, 2, 3, 4, 5)
            windowed.last() shouldBeEqualTo listOf(16, 17, 18, 19, 20)
        }
    }

    @Nested
    inner class WindowedFlow {
        @Test
        fun `windowed flow`() = runTest {
            val windowedCount = AtomicInteger(0)
            val windowedSize = 5
            val windowedStep = 1

            val windowed = flowRangeOf(1, 20).log("source")
                .windowedFlow(windowedSize, windowedStep).log("windowed")
                .onEach { windowed ->
                    val items = windowed.toList()
                    items.size shouldBeLessOrEqualTo windowedSize
                    windowedCount.incrementAndGet()
                }
                .toList()

            windowedCount.get() shouldBeEqualTo 16
            windowed shouldHaveSize 16
            windowed.first().toList() shouldBeEqualTo listOf(1, 2, 3, 4, 5)
            windowed.last().toList() shouldBeEqualTo listOf(16, 17, 18, 19, 20)
        }

        @Test
        fun `windowed flow with remaining`() = runTest {
            val windowedCount = AtomicInteger(0)
            val windowedSize = 5
            val windowedStep = 1

            val windowed = flowRangeOf(1, 20).log("source")
                .windowedFlow(windowedSize, windowedStep, true).log("windowed")
                .onEach { windowed ->
                    val items = windowed.toList()
                    items.size shouldBeLessOrEqualTo windowedSize
                    windowedCount.incrementAndGet()
                }
                .toList()

            windowedCount.get() shouldBeEqualTo 20
            windowed shouldHaveSize 20
            windowed.first().toList() shouldBeEqualTo listOf(1, 2, 3, 4, 5)
            windowed.last().toList() shouldBeEqualTo listOf(20)
        }

        @Test
        fun `windowed flow no duplicated`() = runTest {
            val windowedCount = AtomicInteger(0)
            val windowedSize = 5
            val windowedStep = 5

            val windowed = flowRangeOf(1, 20).log("source")
                .windowedFlow(windowedSize, windowedStep).log("windowed")
                .onEach { windowed ->
                    val items = windowed.toList()
                    items.size shouldBeEqualTo windowedSize
                    windowedCount.incrementAndGet()
                }
                .toList()

            windowedCount.get() shouldBeEqualTo 4
            windowed shouldHaveSize 4
            windowed.first().toList() shouldBeEqualTo listOf(1, 2, 3, 4, 5)
            windowed.last().toList() shouldBeEqualTo listOf(16, 17, 18, 19, 20)
        }
    }
}
