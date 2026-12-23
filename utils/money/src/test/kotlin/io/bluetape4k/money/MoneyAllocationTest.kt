package io.bluetape4k.money

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.logging.KLogging
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import javax.money.MonetaryAmount

class MoneyAllocationTest {

    companion object: KLogging()

    private fun List<MonetaryAmount>.values() = map { it.bigDecimalValue.stripTrailingZeros().toPlainString() }

    @Test
    fun `원 단위 균등 분할은 앞에서부터 잔액을 배정한다`() {
        moneyOf(10_000, KRW).split(3).values() shouldBeEqualTo listOf("3334", "3333", "3333")
        moneyOf(-2, KRW).split(4).values() shouldBeEqualTo listOf("-1", "-1", "0", "0")
        moneyOf(0, USD).split(1).values() shouldBeEqualTo listOf("0")
    }

    @Test
    fun `센트 배분과 환불에서 잔여분과 입력 순서를 지킨다`() {
        val weights = listOf(1L, 2L, 0L)
        val amount = fastMoneyOf(BigDecimal("0.05"), USD)
        amount.allocate(weights).values() shouldBeEqualTo listOf("0.02", "0.03", "0")
        amount.negate().allocate(weights).values() shouldBeEqualTo listOf("-0.02", "-0.03", "0")
        moneyOf(1, KRW).allocate(listOf(0L, 1L, 3L, 3L)).values() shouldBeEqualTo listOf("0", "0", "1", "0")
    }

    @Test
    fun `큰 금액과 가중치의 합과 곱이 Long 범위를 넘어도 정확하다`() {
        val amount = moneyOf(BigDecimal("10000000000000000000000000000.01"), USD)
        val shares = amount.allocate(listOf(Long.MAX_VALUE, Long.MAX_VALUE))
        shares.values() shouldBeEqualTo listOf("5000000000000000000000000000.01", "5000000000000000000000000000")
        shares.sumOf { it.bigDecimalValue }.compareTo(amount.bigDecimalValue) shouldBeEqualTo 0
        shares.all { it.currency == USD } shouldBeEqualTo true
    }

    @Test
    fun `몫의 유효 숫자가 기본 Money 정밀도를 넘어도 합계를 유지한다`() {
        val amount = moneyOf(BigDecimal("1E+300"), KRW)
        val parts = amount.split(3)
        parts.sumOf { it.bigDecimalValue }.compareTo(amount.bigDecimalValue) shouldBeEqualTo 0
        parts.values() shouldBeEqualTo amount.allocate(listOf(1L, 1L, 1L)).values()
    }

    @Test
    fun `분할 수와 가중치 및 최소 단위 위반을 거부한다`() {
        val amount = moneyOf(1, KRW)
        for (n in listOf(0, -1)) assertFailsWith<IllegalArgumentException> { amount.split(n) }
        for (weights in listOf(emptyList(), listOf(0L, 0L), listOf(-1L, 2L))) {
            assertFailsWith<IllegalArgumentException> { amount.allocate(weights) }
        }
        val fraction = moneyOf(BigDecimal("0.001"), USD)
        assertFailsWith<IllegalArgumentException> { fraction.split(2) }
        assertFailsWith<IllegalArgumentException> { fraction.allocate(listOf(1L)) }
    }
}
