package io.bluetape4k.probabilistic.bloomfilter

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeFalse
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeGreaterThan
import io.bluetape4k.assertions.shouldBeTrue
import org.junit.jupiter.api.Test

class InMemoryCountingBloomFilterTest {

    @Test
    fun `중복 삽입은 counter를 누적하고 한 번 제거해도 membership을 유지한다`() {
        val filter = countingBloomFilter<String>(expectedInsertions = 100L, fpp = 0.01, maxCounter = 4)

        filter.add("alpha").shouldBeTrue()
        filter.add("alpha").shouldBeTrue()
        filter.activeCounterCount shouldBeGreaterThan 0L
        filter.mightContain("alpha").shouldBeTrue()

        filter.remove("alpha").shouldBeTrue()
        filter.mightContain("alpha").shouldBeTrue()

        filter.remove("alpha").shouldBeTrue()
        filter.mightContain("alpha").shouldBeFalse()
        filter.isEmpty.shouldBeTrue()
    }

    @Test
    fun `counter는 maxCounter에서 포화되고 overflow하지 않는다`() {
        val filter = countingBloomFilter<String>(
            expectedInsertions = 1L,
            fpp = 0.5,
            maxCounter = 2,
            hasher = BloomHasher { byteArrayOf(1) },
        )

        filter.add("alpha").shouldBeTrue()
        filter.add("alpha").shouldBeTrue()
        filter.add("alpha").shouldBeFalse()
        filter.saturatedCounterCount shouldBeGreaterThan 0L

        filter.remove("alpha").shouldBeTrue()
        filter.mightContain("alpha").shouldBeTrue()
        filter.remove("alpha").shouldBeTrue()
        filter.mightContain("alpha").shouldBeFalse()
        filter.remove("alpha").shouldBeFalse()
    }

    @Test
    fun `counter가 0인 미삽입 원소 제거는 상태를 바꾸지 않는다`() {
        val filter = countingBloomFilter<String>(expectedInsertions = 100L, fpp = 0.01)

        filter.remove("missing").shouldBeFalse()
        filter.isEmpty.shouldBeTrue()
        filter.mightContain("missing").shouldBeFalse()
    }

    @Test
    fun `삽입하지 않은 충돌 원소 제거는 false negative를 만들 수 있다`() {
        val filter = countingBloomFilter<String>(
            expectedInsertions = 1L,
            fpp = 0.5,
            hasher = BloomHasher { byteArrayOf(1) },
        )

        filter.add("inserted")
        filter.remove("never-added").shouldBeTrue()

        filter.mightContain("inserted").shouldBeFalse()
    }

    @Test
    fun `clear는 모든 counter와 진단 값을 초기화한다`() {
        val filter = countingBloomFilter<String>(expectedInsertions = 100L, fpp = 0.01, maxCounter = 2)
        filter.add("alpha")
        filter.add("alpha")

        filter.clear()

        filter.isEmpty.shouldBeTrue()
        filter.activeCounterCount shouldBeEqualTo 0L
        filter.saturatedCounterCount shouldBeEqualTo 0L
        filter.mightContain("alpha").shouldBeFalse()
    }

    @Test
    fun `maxCounter는 byte counter 범위 안에서만 허용한다`() {
        assertFailsWith<IllegalArgumentException> {
            countingBloomFilter<String>(maxCounter = 0)
        }
        assertFailsWith<IllegalArgumentException> {
            countingBloomFilter<String>(maxCounter = 256)
        }
    }
}
