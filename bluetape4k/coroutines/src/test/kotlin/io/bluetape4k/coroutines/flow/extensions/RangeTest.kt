package io.bluetape4k.coroutines.flow.extensions

import app.cash.turbine.test
import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.logging.coroutines.KLoggingChannel
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

class RangeTest: AbstractFlowTest() {

    companion object: KLoggingChannel()

    @Test
    fun `최댓값까지 정확히 방출한다`() = runTest {
        flowRangeOf(Int.MAX_VALUE, 1).toList() shouldBeEqualTo listOf(Int.MAX_VALUE)
        flowRangeOf(Long.MAX_VALUE, 1).toList() shouldBeEqualTo listOf(Long.MAX_VALUE)
        flowRangeInt(Int.MAX_VALUE - 1, 2).toList() shouldBeEqualTo listOf(Int.MAX_VALUE - 1, Int.MAX_VALUE)
        flowRangeLong(Long.MAX_VALUE - 1, 2).toList() shouldBeEqualTo listOf(Long.MAX_VALUE - 1, Long.MAX_VALUE)
    }

    @Test
    fun `최솟값에서 음수 개수는 빈 범위다`() = runTest {
        flowRangeOf(Int.MIN_VALUE, -1).take(1).test { awaitComplete() }
        flowRangeOf(Long.MIN_VALUE, -1).take(1).test { awaitComplete() }
        flowRangeInt(Int.MIN_VALUE, Int.MIN_VALUE).take(1).test { awaitComplete() }
        flowRangeLong(Long.MIN_VALUE, Int.MIN_VALUE).take(1).test { awaitComplete() }
    }

    @Test
    fun `마지막 값이 표현 범위를 벗어나면 생성 시 거부한다`() {
        assertFailsWith<IllegalArgumentException> { flowRangeOf(Int.MAX_VALUE, 2) }
        assertFailsWith<IllegalArgumentException> { flowRangeOf(Long.MAX_VALUE, 2) }
        assertFailsWith<IllegalArgumentException> { flowRangeInt(Int.MAX_VALUE, 2) }
        assertFailsWith<IllegalArgumentException> { flowRangeLong(Long.MAX_VALUE, 2) }
    }

    @Test
    fun `empty range`() = runTest {
        flowRangeOf(0, 0).test { awaitComplete() }
        flowRangeOf(0, -1).test { awaitComplete() }

        flowRangeOf(0L, 0).test { awaitComplete() }
        flowRangeOf(0L, -1).test { awaitComplete() }
    }

    @Test
    fun `range of int`() = runTest {
        flowRangeInt(0, 3).log("rangeInt")
            .test {
                awaitItem() shouldBeEqualTo 0
                awaitItem() shouldBeEqualTo 1
                awaitItem() shouldBeEqualTo 2
                awaitComplete()
            }
    }

    @Test
    fun `range of long`() = runTest {
        flowRangeLong(0L, 3).log("rangeLong")
            .test {
                awaitItem() shouldBeEqualTo 0L
                awaitItem() shouldBeEqualTo 1L
                awaitItem() shouldBeEqualTo 2L
                awaitComplete()
            }
    }
}
