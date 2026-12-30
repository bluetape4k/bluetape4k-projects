package io.bluetape4k.assertions

import org.junit.jupiter.api.Test
import org.opentest4j.AssertionFailedError

class SinglePassContainmentTest {
    private fun once(vararg values: Int) = values.asSequence().constrainOnce().asIterable()

    @Test
    fun `일회성 입력과 중복 기대값을 한 번만 읽는다`() {
        val source = once(1, 2, 3)
        check(source.shouldContainAll(once(2, 1, 2)) === source)
        once(1, 2, 3) shouldContainAny once(4, 2)
        once(1, 2, 3) shouldContainNone once(4, 5)
        once(1, 2, 3).shouldNotContainAny(4, 5)
        once(1, 2, 3).shouldNotContainAll(1, 4)
        assertFailsWith<AssertionFailedError> { once(1, 2).shouldNotContainAll(2, 1) }
        listOf<Int?>(null, 1) shouldContainAll listOf(null, null)
    }

    @Test
    fun `결과가 확정되면 뒤의 원소를 읽지 않는다`() {
        fun prefix() = sequence { yield(1); yield(2); error("불필요한 순회") }.constrainOnce().asIterable()
        prefix().shouldContainAll(2, 1)
        prefix().shouldContainAny(3, 2)
        assertFailsWith<AssertionFailedError> { prefix().shouldNotContainAny(2, 3) }
    }

    @Test
    fun `일치한 뒤 지연 기대값을 추가로 요청하지 않는다`() {
        val expected = sequence { yield(2); error("불필요한 기대값 순회") }.asIterable()
        listOf(1, 2) shouldContainAny expected
        var traversals = 0
        val source = object: AbstractCollection<Int>() {
            override val size = 2
            override fun iterator(): Iterator<Int> {
                traversals++
                return listOf(1, 2).iterator()
            }
        }
        source shouldContainAny once(4, 2)
        check(traversals == 1)
        assertFailsWith<AssertionFailedError> { source shouldContainAny once(4, 5) }
        check(traversals == 2)
        sortedSetOf(String.CASE_INSENSITIVE_ORDER, "Kotlin") shouldContainAny listOf("kotlin")
    }

    @Test
    fun `빈 기대값은 원본 순회 없이 판정한다`() {
        val unused = Iterable<Int> { error("불필요한 순회") }
        unused shouldContainAll once()
        unused shouldContainNone once()
        assertFailsWith<AssertionFailedError> { unused shouldContainAny once() }
        once() shouldContainNone once(1)
    }

    @Test
    fun `실패 진단에 누락 값과 일치 값을 남긴다`() {
        val all = assertFailsWith<AssertionFailedError> { once(1) shouldContainAll once(2, 3) }
        check(all.message.orEmpty().contains("missing: [<2>, <3>]"))
        val any = assertFailsWith<AssertionFailedError> { once(1) shouldContainAny once(2, 3) }
        check(any.message.orEmpty().contains("contained none"))
        val none = assertFailsWith<AssertionFailedError> { once(1, 2) shouldContainNone once(4, 2) }
        check(none.message.orEmpty().contains("contained: [<2>]"))
    }
}
