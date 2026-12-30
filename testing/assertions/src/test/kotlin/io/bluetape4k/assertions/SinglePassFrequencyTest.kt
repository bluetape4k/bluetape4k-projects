package io.bluetape4k.assertions

import org.junit.jupiter.api.Test
import org.opentest4j.AssertionFailedError

class SinglePassFrequencyTest {
    private fun once(vararg items: Int?) = items.asSequence().constrainOnce().asIterable()

    @Test
    fun `양쪽 일회성 입력의 중복 횟수가 다르면 빈도표를 보고한다`() {
        val failure = assertFailsWith<AssertionFailedError> {
            once(1, 2) shouldContainSame once(1, 1)
        }
        check(failure.expected.value == mapOf(1 to 2))
        check(failure.actual.value == mapOf(1 to 1, 2 to 1))
        check(failure.message.orEmpty().contains("same elements"))
    }

    @Test
    fun `null과 중복을 포함한 일회성 입력은 순서와 무관하게 비교한다`() {
        val actual = once(null, 2, null)
        check(actual.shouldContainSame(once(2, null, null)) === actual)
        assertFailsWith<AssertionFailedError> { once(null, null) shouldContainSame once(null) }
    }
}
