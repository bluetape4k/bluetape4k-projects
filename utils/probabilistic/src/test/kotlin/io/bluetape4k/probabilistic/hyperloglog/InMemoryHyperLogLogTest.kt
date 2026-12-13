package io.bluetape4k.probabilistic.hyperloglog

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeFalse
import io.bluetape4k.assertions.shouldBeInRange
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.probabilistic.bloomfilter.BloomHasher
import org.junit.jupiter.api.Test

class InMemoryHyperLogLogTest {

    @Test
    fun `빈 필터는 0을 반환한다`() {
        val hll = hyperLogLog<String>(precision = 10)

        hll.count() shouldBeEqualTo 0L
        hll.registerCount shouldBeEqualTo (1 shl 10)
    }

    @Test
    fun `중복 원소는 cardinality를 증가시키지 않는다`() {
        val hll = hyperLogLog<String>(precision = 10)

        hll.add("alpha").shouldBeTrue()
        hll.add("alpha").shouldBeFalse()

        hll.count() shouldBeInRange 1L..1L
    }

    @Test
    fun `작은 cardinality는 linear counting으로 추정한다`() {
        val hll = hyperLogLog<String>(precision = 10)

        repeat(100) { hll.add("value-$it") }

        hll.count() shouldBeInRange 90L..110L
    }

    @Test
    fun `큰 cardinality는 설정된 오차 범위 안에서 추정한다`() {
        val hll = hyperLogLog<String>(precision = 14)

        repeat(10_000) { hll.add("value-$it") }

        hll.count() shouldBeInRange 9_700L..10_300L
    }

    @Test
    fun `clear는 register를 초기화한다`() {
        val hll = hyperLogLog<String>(precision = 10)
        repeat(100) { hll.add("value-$it") }

        hll.clear()

        hll.count() shouldBeEqualTo 0L
    }

    @Test
    fun `호환 가능한 필터는 merge한다`() {
        val first = hyperLogLog<String>(precision = 10)
        val second = hyperLogLog<String>(precision = 10)
        first.add("a")
        first.add("b")
        second.add("b")
        second.add("c")

        first.merge(second)

        first.count() shouldBeInRange 3L..3L
    }

    @Test
    fun `precision이 다르면 merge를 거부한다`() {
        val first = hyperLogLog<String>(precision = 10)
        val second = hyperLogLog<String>(precision = 11)

        assertFailsWith<IllegalArgumentException> { first.merge(second) }
    }

    @Test
    fun `hasher가 다르면 merge를 거부한다`() {
        val first = hyperLogLog<String>(precision = 10, hasher = BloomHasher { it.toByteArray() })
        val second = hyperLogLog<String>(precision = 10, hasher = BloomHasher { it.toByteArray() })

        assertFailsWith<IllegalArgumentException> { first.merge(second) }
    }

    @Test
    fun `precision은 지원 범위를 벗어나면 거부한다`() {
        assertFailsWith<IllegalArgumentException> { hyperLogLog<String>(precision = 3) }
        assertFailsWith<IllegalArgumentException> { hyperLogLog<String>(precision = 21) }
    }
}
