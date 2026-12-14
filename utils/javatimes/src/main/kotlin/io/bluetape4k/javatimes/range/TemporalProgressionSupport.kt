package io.bluetape4k.javatimes.range

import io.bluetape4k.javatimes.minus
import io.bluetape4k.javatimes.plus
import io.bluetape4k.javatimes.toEpochDay
import io.bluetape4k.javatimes.toEpochMillis
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.Period
import java.time.ZonedDateTime
import java.time.DateTimeException
import java.time.temporal.ChronoUnit
import java.time.temporal.Temporal
import java.time.temporal.TemporalAmount
import java.util.*

/**
 * 진행 단계의 타입별 계산 계약입니다.
 *
 * `TemporalAmount`의 사용자 구현은 이 모델에 들어오기 전에 거부되므로,
 * 이후 계산은 `Duration` 또는 단일 단위 `Period`만 다룹니다.
 */
internal sealed interface TemporalProgressionStep {
    val amount: TemporalAmount
    val direction: Int

    data class DurationStep(val duration: Duration): TemporalProgressionStep {
        override val amount: TemporalAmount get() = duration
        override val direction: Int = when {
            duration.isZero -> 0
            duration.isNegative -> -1
            else -> 1
        }
    }

    data class PeriodStep(
        val period: Period,
        val unit: ChronoUnit,
        val unitAmount: Long,
    ): TemporalProgressionStep {
        override val amount: TemporalAmount get() = period
        override val direction: Int = unitAmount.compareTo(0)
    }
}

internal fun classifyTemporalProgressionStep(step: TemporalAmount): TemporalProgressionStep = when (step) {
    is Duration -> {
        require(!step.isZero) { "step must be non-zero: type=${step.javaClass.name}" }
        TemporalProgressionStep.DurationStep(step)
    }
    is Period -> classifySingleUnitPeriod(step)
    else -> throw IllegalArgumentException(
        "Only Duration or single-unit Period is supported: type=${step.javaClass.name}"
    )
}

private fun classifySingleUnitPeriod(period: Period): TemporalProgressionStep.PeriodStep {
    val nonZeroUnits = buildList {
        if (period.years != 0) add(ChronoUnit.YEARS to period.years.toLong())
        if (period.months != 0) add(ChronoUnit.MONTHS to period.months.toLong())
        if (period.days != 0) add(ChronoUnit.DAYS to period.days.toLong())
    }
    require(nonZeroUnits.size == 1) {
        "Period must contain exactly one non-zero unit: type=${period.javaClass.name}"
    }
    val (unit, unitAmount) = nonZeroUnits.single()
    return TemporalProgressionStep.PeriodStep(period, unit, unitAmount)
}

/**
 * `start == end`인 singleton/empty에서도 `plus` 호출 없이 적용 가능성만 검증합니다.
 */
internal fun <T> validateStepCompatibility(
    start: T,
    step: TemporalProgressionStep,
) where T: Temporal, T: Comparable<T> {
    when (step) {
        is TemporalProgressionStep.DurationStep ->
            require(start !is LocalDate) {
                "Unsupported temporal step: temporalType=${start::class.qualifiedName}"
            }

        is TemporalProgressionStep.PeriodStep -> {
            require(
                start is Instant || start is LocalDate || start is LocalDateTime ||
                    start is OffsetDateTime || start is ZonedDateTime
            ) {
                "Unsupported temporal step: temporalType=${start::class.qualifiedName}"
            }
            require(start !is Instant || step.unit == ChronoUnit.DAYS) {
                "Unsupported temporal step: temporalType=${start::class.qualifiedName}"
            }
        }
    }
}

internal fun checkedIndexIncrement(index: Long): Long = Math.addExact(index, 1L)

internal fun checkedUnitIndex(index: Long, unitAmount: Long): Long =
    Math.multiplyExact(index, unitAmount)

internal sealed interface CandidateResult<out T> {
    data class Value<T>(val value: T): CandidateResult<T>
    data class TemporalOverflow(val cause: DateTimeException): CandidateResult<Nothing>
}

@Suppress("UNCHECKED_CAST")
internal fun <T> indexedTemporalCandidate(
    start: T,
    index: Long,
    step: TemporalProgressionStep.PeriodStep,
): T where T: Temporal, T: Comparable<T> {
    require(
        start is Instant || start is LocalDate || start is LocalDateTime ||
            start is OffsetDateTime || start is ZonedDateTime
    ) {
        "Unsupported temporal step: temporalType=${start::class.qualifiedName}"
    }
    val amount = checkedUnitIndex(index, step.unitAmount)
    return start.plus(amount, step.unit) as T
}

internal fun <T> candidateOrBoundary(
    start: T,
    index: Long,
    step: TemporalProgressionStep.PeriodStep,
): CandidateResult<T> where T: Temporal, T: Comparable<T> = try {
    CandidateResult.Value(indexedTemporalCandidate(start, index, step))
} catch (e: ArithmeticException) {
    throw IllegalArgumentException(
        "Indexed temporal step arithmetic overflow: temporalType=${start::class.qualifiedName}", e
    )
} catch (e: DateTimeException) {
    CandidateResult.TemporalOverflow(e)
}

internal fun <T> validateFirstCandidate(
    start: T,
    step: TemporalProgressionStep,
): T where T: Temporal, T: Comparable<T> = try {
    @Suppress("UNCHECKED_CAST")
    when (step) {
        is TemporalProgressionStep.DurationStep -> start.plus(step.duration) as T
        is TemporalProgressionStep.PeriodStep -> when (val result = candidateOrBoundary(start, 1L, step)) {
            is CandidateResult.Value -> result.value
            is CandidateResult.TemporalOverflow -> throw IllegalArgumentException(
                "Unsupported temporal step: temporalType=${start::class.qualifiedName}", result.cause
            )
        }
    }
} catch (e: IllegalArgumentException) {
    throw e
} catch (e: DateTimeException) {
    throw IllegalArgumentException(
        "Unsupported temporal step: temporalType=${start::class.qualifiedName}", e
    )
} catch (e: ArithmeticException) {
    throw IllegalArgumentException(
        "Unsupported temporal step: temporalType=${start::class.qualifiedName}", e
    )
}

/**
 * 단일 단위 `Period`의 마지막 후보를 시작점 기준 indexed 계산으로 찾습니다.
 * 유효한 후보를 지수적으로 확장한 뒤 이진 탐색하므로 전체 후보를 materialize하지 않습니다.
 */
internal fun <T> getPeriodProgressionLastElement(
    start: T,
    end: T,
    step: TemporalProgressionStep.PeriodStep,
): T where T: Temporal, T: Comparable<T> {
    if (start == end) return start

    fun isWithin(candidate: T): Boolean =
        if (step.direction > 0) candidate <= end else candidate >= end

    var low = 0L
    var high = 1L
    while (true) {
        val result = candidateOrBoundary(start, high, step)
        val candidate = when (result) {
            is CandidateResult.Value -> result.value
            is CandidateResult.TemporalOverflow -> break
        }
        if (!isWithin(candidate)) break

        low = high
        high = try {
            Math.multiplyExact(high, 2L)
        } catch (e: ArithmeticException) {
            throw IllegalArgumentException(
                "Indexed temporal step arithmetic overflow: temporalType=${start::class.qualifiedName}", e
            )
        }
    }

    while (high - low > 1L) {
        val middle = low + (high - low) / 2L
        val result = candidateOrBoundary(start, middle, step)
        val candidate = when (result) {
            is CandidateResult.Value -> result.value
            is CandidateResult.TemporalOverflow -> {
                high = middle
                continue
            }
        }
        if (isWithin(candidate)) low = middle else high = middle
    }

    return when (val result = candidateOrBoundary(start, low, step)) {
        is CandidateResult.Value -> result.value
        is CandidateResult.TemporalOverflow -> throw IllegalArgumentException(
            "Indexed temporal step overflow before a valid endpoint: temporalType=${start::class.qualifiedName}",
            result.cause
        )
    }
}

/**
 * 모듈로 연산을 수행합니다. 음수 결과를 양수로 변환합니다.
 */
private fun mod(a: Int, b: Int): Int {
    val mod = a % b
    return if (mod >= 0) mod else mod + b
}

/**
 * 모듈로 연산을 수행합니다. 음수 결과를 양수로 변환합니다.
 */
private fun mod(a: Long, b: Long): Long {
    val mod = a % b
    return if (mod >= 0) mod else mod + b
}

/**
 * 두 값의 모듈로 차이를 계산합니다.
 */
private fun differenceModulo(a: Int, b: Int, c: Int): Int =
    mod(mod(a, c) - mod(b, c), c)

/**
 * 두 값의 모듈로 차이를 계산합니다.
 */
private fun differenceModulo(a: Long, b: Long, c: Long): Long =
    mod(mod(a, c) - mod(b, c), c)

//internal fun getProgressionLastElement(start: Instant, end: Instant, stepMillis: Long): Instant = when {
//    stepMillis > 0 -> end.minusMillis(differenceModulo(end.toEpochMilli(), start.toEpochMilli(), stepMillis))
//    stepMillis < 0 -> end.plusMillis(differenceModulo(start.toEpochMilli(), end.toEpochMilli(), -stepMillis))
//    else           -> throw IllegalArgumentException("stepMillis must not be zero")
//}

/**
 * [Date] 타입의 진행(progression)에서 마지막 요소를 계산합니다.
 *
 * @param start 시작 시각
 * @param end 종료 시각
 * @param stepMillis 단계 크기 (밀리초)
 * @return 진행의 마지막 요소
 */
@Suppress("UNCHECKED_CAST")
internal fun <T: Date> getProgressionLastElement(start: T, end: T, stepMillis: Long): T = when {
    stepMillis > 0 -> (end - differenceModulo(end.time, start.time, stepMillis)) as T
    stepMillis < 0 -> (end + differenceModulo(start.time, end.time, -stepMillis)) as T
    else           -> throw IllegalArgumentException("stepMillis must not be zero")
}

/**
 * [Temporal] 타입의 진행(progression)에서 마지막 요소를 계산합니다.
 *
 * @param start 시작 시각
 * @param end 종료 시각
 * @param stepMillis 단계 크기 (밀리초 또는 일)
 * @return 진행의 마지막 요소
 */
@Suppress("UNCHECKED_CAST")
internal fun <T> getProgressionLastElement(start: T, end: T, stepMillis: Long): T
        where T: Temporal, T: Comparable<T> {
    return if (end.isSupported(ChronoUnit.MILLIS)) {
        when {
            stepMillis > 0 -> end.minus(
                differenceModulo(end.toEpochMillis(), start.toEpochMillis(), stepMillis),
                ChronoUnit.MILLIS
            ) as T

            stepMillis < 0 -> end.plus(
                differenceModulo(start.toEpochMillis(), end.toEpochMillis(), -stepMillis),
                ChronoUnit.MILLIS
            ) as T

            else           -> throw IllegalArgumentException("stepMillis must not be zero")
        }
    } else {
        when {
            stepMillis > 0 -> end.minus(
                differenceModulo(end.toEpochDay(), start.toEpochDay(), stepMillis),
                ChronoUnit.DAYS
            ) as T

            stepMillis < 0 -> end.plus(
                differenceModulo(start.toEpochDay(), end.toEpochDay(), -stepMillis),
                ChronoUnit.DAYS
            ) as T

            else           -> throw IllegalArgumentException("stepMillis must not be zero")
        }
    }
}
