package io.bluetape4k.assertions

import org.junit.jupiter.api.Test
import org.opentest4j.AssertionFailedError

class IterableEmptinessTest {
    @Test
    fun `null과 빈 입력은 원본을 반환한다`() {
        val absent: Iterable<Int>? = null
        val empty = emptySequence<Int>().constrainOnce().asIterable()
        check(absent.shouldBeEmpty() == null)
        check(empty.shouldBeEmpty() === empty)
    }

    @Test
    fun `첫 원소의 존재만 확인하고 실패 메시지도 원본을 읽지 않는다`() {
        val source = object: Iterable<Int?> {
            override fun iterator() = sequence {
                yield(null)
                error("두 번째 원소 접근")
            }.iterator()

            override fun toString(): String = error("원본 문자열 변환")
        }
        val failure = assertFailsWith<AssertionFailedError> { source.shouldBeEmpty() }
        check(failure.message.orEmpty().contains("empty"))
    }

    @Test
    fun `긴 지연 입력은 첫 항목까지만 생성한다`() {
        var generated = 0
        val input = sequence { repeat(10_000) { yield(++generated) } }
        assertFailsWith<AssertionFailedError> { input.asIterable().shouldBeEmpty() }
        check(generated == 1)
    }
}
