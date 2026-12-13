package io.bluetape4k.javatimes.range

import java.io.InvalidObjectException
import java.io.ObjectInputStream
import java.io.ObjectStreamException
import java.io.Serializable
import java.time.LocalDate
import java.time.Period

/**
 * 양의 단일 단위 [Period]로 날짜를 순회하는 closed range를 만듭니다.
 *
 * 이 named factory만 기본 `Period.ofDays(1)`을 제공하며, `..` 연산자는
 * 월말 보정과 기본 단계가 드러나지 않으므로 제공하지 않습니다.
 */
fun localDateClosedRangeOf(
    start: LocalDate,
    endInclusive: LocalDate,
    step: Period = Period.ofDays(1),
): LocalDateClosedRange = LocalDateClosedRange(start, endInclusive, step)

/**
 * 양의 단일 단위 [Period]로 날짜를 순회하는 opened range를 만듭니다.
 *
 * 시작일은 포함하고 종료일은 제외하며, 기본 단계는 `Period.ofDays(1)`입니다.
 * `until` 연산자는 기본 단계와 월말 semantics를 숨기므로 제공하지 않습니다.
 */
fun localDateOpenedRangeOf(
    start: LocalDate,
    endExclusive: LocalDate,
    step: Period = Period.ofDays(1),
): LocalDateOpenedRange = LocalDateOpenedRange(start, endExclusive, step)

/**
 * 시작일과 종료일을 모두 포함하는 LocalDate range입니다.
 *
 * 단계는 양의 단일 단위 [Period]만 허용하고, [contains]는 단계 일치 여부가
 * 아닌 계산된 `endInclusive`까지의 progression interval membership만 판정합니다.
 * 단계 일치 여부는 progression을 순회해 확인할 수 있습니다. 기본 단계와
 * 월말 semantics를 숨기는 `..` 연산자는 제공하지 않습니다.
 */
class LocalDateClosedRange(
    start: LocalDate,
    private val requestedEndInclusive: LocalDate,
    step: Period,
): TemporalClosedProgression<LocalDate>(start, requestedEndInclusive, step),
    ClosedRange<LocalDate> {

    companion object {
        private const val serialVersionUID: Long = 1L
    }

    init {
        require(first <= requestedEndInclusive) {
            "start[$first] <= endInclusive[$requestedEndInclusive] 이어야 합니다."
        }
        val localDateStep = classifyTemporalProgressionStep(step)
        require(localDateStep is TemporalProgressionStep.PeriodStep && localDateStep.direction > 0) {
            "LocalDate range step은 양의 단일 Period여야 합니다."
        }
    }

    override val start: LocalDate get() = first

    /** 단계에 맞춰 실제로 도달 가능한 마지막 날짜입니다. */
    override val endInclusive: LocalDate get() = last

    override fun contains(value: LocalDate): Boolean =
        first <= value && value <= endInclusive

    override fun isEmpty(): Boolean = false

    override fun toString(): String = "$first..$last step $step"

    @Suppress("unused")
    private fun writeReplace(): Any = LocalDateClosedRangeSerializationProxy(
        first,
        requestedEndInclusive,
        this.step as Period,
    )

    @Suppress("UNUSED_PARAMETER")
    private fun readObject(input: ObjectInputStream): Unit =
        throw InvalidObjectException("Serialization proxy required")
}

/**
 * 시작일은 포함하고 종료일은 제외하는 LocalDate range입니다.
 *
 * 단계는 양의 단일 단위 [Period]만 허용하고, [contains]는 단계 일치 여부가
 * 아닌 요청된 exclusive 경계까지의 interval membership만 판정합니다. 기본 단계와
 * 월말 semantics를 숨기는 `until` 연산자는 제공하지 않습니다.
 */
class LocalDateOpenedRange(
    start: LocalDate,
    endExclusive: LocalDate,
    step: Period,
): TemporalOpenedProgression<LocalDate>(start, endExclusive, step) {

    companion object {
        private const val serialVersionUID: Long = 1L
    }

    init {
        require(first <= endExclusive) {
            "start[$first] <= endExclusive[$endExclusive] 이어야 합니다."
        }
        val localDateStep = classifyTemporalProgressionStep(step)
        require(localDateStep is TemporalProgressionStep.PeriodStep && localDateStep.direction > 0) {
            "LocalDate range step은 양의 단일 Period여야 합니다."
        }
    }

    val start: LocalDate get() = first

    val endExclusive: LocalDate get() = exclusiveEnd

    fun contains(value: LocalDate): Boolean = first <= value && value < endExclusive

    override fun isEmpty(): Boolean = first >= endExclusive

    override fun toString(): String = "$first until $endExclusive step $step"

    @Suppress("unused")
    private fun writeReplace(): Any = LocalDateOpenedRangeSerializationProxy(
        first,
        endExclusive,
        this.step as Period,
    )

    @Suppress("UNUSED_PARAMETER")
    private fun readObject(input: ObjectInputStream): Unit =
        throw InvalidObjectException("Serialization proxy required")
}

private data class LocalDateClosedRangeSerializationProxy(
    val start: LocalDate?,
    val endInclusive: LocalDate?,
    val step: Period?,
): Serializable {
    companion object {
        private const val serialVersionUID: Long = 1L
    }

    @Throws(ObjectStreamException::class)
    private fun readResolve(): Any = try {
        requireNotNull(start) { "start must not be null" }
        requireNotNull(endInclusive) { "endInclusive must not be null" }
        requireNotNull(step) { "step must not be null" }
        localDateClosedRangeOf(start, endInclusive, step)
    } catch (e: IllegalArgumentException) {
        throw InvalidObjectException("Invalid LocalDateClosedRange serialization").also { it.initCause(e) }
    }
}

private data class LocalDateOpenedRangeSerializationProxy(
    val start: LocalDate?,
    val endExclusive: LocalDate?,
    val step: Period?,
): Serializable {
    companion object {
        private const val serialVersionUID: Long = 1L
    }

    @Throws(ObjectStreamException::class)
    private fun readResolve(): Any = try {
        requireNotNull(start) { "start must not be null" }
        requireNotNull(endExclusive) { "endExclusive must not be null" }
        requireNotNull(step) { "step must not be null" }
        localDateOpenedRangeOf(start, endExclusive, step)
    } catch (e: IllegalArgumentException) {
        throw InvalidObjectException("Invalid LocalDateOpenedRange serialization").also { it.initCause(e) }
    }
}
