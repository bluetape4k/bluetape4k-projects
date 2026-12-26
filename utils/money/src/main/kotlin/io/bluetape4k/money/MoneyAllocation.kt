package io.bluetape4k.money

import io.bluetape4k.support.requireGe
import io.bluetape4k.support.requireNotEmpty
import io.bluetape4k.support.requirePositiveNumber
import org.javamoney.moneta.Money
import java.math.BigDecimal
import java.math.BigInteger
import javax.money.MonetaryAmount
import javax.money.MonetaryContextBuilder

/**
 * 금액을 [parts]개로 균등 분할하고 남는 최소 단위는 앞에서부터 하나씩 배정합니다.
 * 환불은 절댓값을 분할한 뒤 부호를 복원합니다.
 *
 * ```kotlin
 * val shares = moneyOf(10_000, KRW).split(3) // 3334원, 3333원, 3333원
 * ```
 *
 * @return 원래 통화로 표시한 분할 금액 목록
 * @throws IllegalArgumentException 분할 수가 양수가 아니거나 통화 최소 단위로 정확히 표현할 수 없는 경우
 */
fun MonetaryAmount.split(parts: Int): List<MonetaryAmount> {
    parts.requirePositiveNumber("parts")
    val units = exactMinorUnits()
    val (quotient, remainder) = units.abs().divideAndRemainder(parts.toBigInteger())
    val extra = remainder.intValueExact()
    return List(parts) { index ->
        val share = if (index < extra) quotient + BigInteger.ONE else quotient
        fromMinorUnits(if (units.signum() < 0) -share else share)
    }
}

/**
 * [weights]에 비례해 최소 단위로 배분합니다. 남은 단위는 잔여분이 큰 순서로,
 * 동률이면 입력 순서로 배정합니다. 가중치가 0인 항목에는 금액을 배정하지 않습니다.
 * 환불은 절댓값을 배분한 뒤 부호를 복원합니다.
 *
 * ```kotlin
 * val shares = moneyOf(BigDecimal("0.05"), USD).allocate(listOf(1L, 2L, 0L))
 * // 0.02 USD, 0.03 USD, 0.00 USD
 * ```
 *
 * @return 원래 통화와 가중치 순서를 유지한 금액 목록
 * @throws IllegalArgumentException 가중치가 비어 있거나 음수를 포함하거나 모두 0인 경우,
 * 또는 통화 최소 단위로 정확히 표현할 수 없는 경우
 */
fun MonetaryAmount.allocate(weights: List<Long>): List<MonetaryAmount> {
    weights.requireNotEmpty("weights")
    val total = weights.sumOf { it.requireGe(0L, "weight").toBigInteger() }
    total.signum().requirePositiveNumber("weights.sum")
    val units = exactMinorUnits()
    val magnitude = units.abs()
    val remainders = ArrayList<BigInteger>(weights.size)
    val shares = weights.mapTo(ArrayList(weights.size)) { weight ->
        val (share, remainder) = (magnitude * weight.toBigInteger()).divideAndRemainder(total)
        remainders.add(remainder)
        share
    }
    val extra = (magnitude - shares.sumOf { it }).intValueExact()
    if (extra > 0) {
        // 안정 정렬이므로 동률인 항목은 입력 순서가 유지된다.
        val order = shares.indices.sortedByDescending { remainders[it] }
        repeat(extra) { shares[order[it]] += BigInteger.ONE }
    }
    return shares.map { fromMinorUnits(if (units.signum() < 0) -it else it) }
}

private fun MonetaryAmount.exactMinorUnits(): BigInteger {
    val scale = currency.defaultFractionDigits.requireGe(0, "currency.defaultFractionDigits")
    val value = number.numberValueExact(BigDecimal::class.java)
    require(value.stripTrailingZeros().scale() <= scale) { "통화 최소 단위로 정확히 표현할 수 없습니다" }
    return value.setScale(scale).unscaledValue()
}

private fun MonetaryAmount.fromMinorUnits(units: BigInteger): MonetaryAmount {
    val value = BigDecimal(units, currency.defaultFractionDigits)
    val result = moneyOf(value, currency)
    if (result.bigDecimalValue.compareTo(value) == 0) return result

    // 큰 정수의 몫은 원금보다 많은 유효 숫자가 필요할 수 있다.
    val context = MonetaryContextBuilder.of(Money::class.java).setPrecision(value.precision()).build()
    return Money.of(value, currency, context)
}
