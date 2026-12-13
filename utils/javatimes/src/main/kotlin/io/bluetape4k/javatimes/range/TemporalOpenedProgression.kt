package io.bluetape4k.javatimes.range

import io.bluetape4k.logging.KLogging
import io.bluetape4k.support.hashOf
import java.io.InvalidObjectException
import java.io.ObjectInputStream
import java.time.DateTimeException
import java.time.temporal.Temporal
import java.time.temporal.TemporalAmount

/**
 * [TemporalOpenedProgression] 인스턴스를 생성합니다. 종료 값은 포함되지 않습니다.
 *
 * ```kotlin
 * val start = LocalDateTime.of(2024, 1, 1, 0, 0)
 * val end = LocalDateTime.of(2024, 1, 4, 0, 0)
 * val progression = temporalOpenedProgression(start, end, Duration.ofDays(1))
 * progression.toList() // [2024-01-01, 2024-01-02, 2024-01-03] (end 제외)
 * ```
 *
 * @param start T
 * @param endExclusive T
 * @param step TemporalAmount
 * @return TemporalOpenedProgression<T>
 */
fun <T> temporalOpenedProgression(
    start: T,
    endExclusive: T,
    step: TemporalAmount,
): TemporalOpenedProgression<T> where T: Temporal, T: Comparable<T> {
    return TemporalOpenedProgression.fromOpendRange(start, endExclusive, step)
}

/**
 * [Temporal] 의 범위를 나타내지만, 마지막 요소를 제외한 Open 된 Range를 표현합니다. `( min <= x < max )` 와 같습니다.
 * Equality는 시작 값, 제외할 종료 값, 단계로 결정하며, 빈 progression은 기존 progression 계약에 따라 서로 같습니다.
 *
 * ```kotlin
 * val start = LocalDateTime.of(2024, 1, 1, 0, 0)
 * val end = LocalDateTime.of(2024, 1, 4, 0, 0)
 * val progression = TemporalOpenedProgression.fromOpendRange(start, end, Duration.ofDays(1))
 * progression.toList() // [2024-01-01, 2024-01-02, 2024-01-03]
 * ```
 *
 * @param start 시작 시각 (포함)
 * @param endExclusive 종료 시각 (제외)
 * @param step 증가 단계
 */
open class TemporalOpenedProgression<T> protected constructor(
    start: T,
    endExclusive: T,
    step: TemporalAmount,
): TemporalClosedProgression<T>(start, endExclusive, step) where T: Temporal, T: Comparable<T> {

    protected val exclusiveEnd: T = endExclusive

    @Transient
    private lateinit var openedProgressionStep: TemporalProgressionStep

    init {
        openedProgressionStep = classifyTemporalProgressionStep(step)
    }

    companion object: KLogging() {
        @JvmStatic
        fun <T> fromOpendRange(
            start: T,
            endExclusive: T,
            step: TemporalAmount,
        ): TemporalOpenedProgression<T> where T: Temporal, T: Comparable<T> {
            return TemporalOpenedProgression(start, endExclusive, step)
        }
    }

    /**
     * 열린 종료 경계를 기준으로 비어 있는지 반환합니다.
     *
     * [last]는 부모 closed progression의 계산된 마지막 요소이므로 열린 경계를 표현하는 데 사용하지 않습니다.
     */
    override fun isEmpty(): Boolean =
        if (openedProgressionStep.direction > 0) first >= exclusiveEnd else first <= exclusiveEnd

    @Suppress("UNCHECKED_CAST")
    override fun sequence(): Sequence<T> {
        val stepModel = openedProgressionStep
        return sequence seq@{
            when (stepModel) {
                is TemporalProgressionStep.DurationStep -> {
                    @Suppress("UNCHECKED_CAST")
                    var current = first
                    fun canContinue(value: T): Boolean =
                        if (stepModel.direction > 0) value < exclusiveEnd else value > exclusiveEnd

                    while (canContinue(current)) {
                        yield(current)
                        current = try {
                            current.plus(stepModel.duration) as T
                        } catch (e: DateTimeException) {
                            break
                        } catch (e: ArithmeticException) {
                            throw IllegalArgumentException(
                                "Indexed temporal step arithmetic overflow: " +
                                        "temporalType=${first::class.qualifiedName}",
                                e,
                            )
                        }
                    }
                }

                is TemporalProgressionStep.PeriodStep -> {
                    var current = first
                    var index = 0L
                    fun canContinue(value: T): Boolean =
                        if (stepModel.direction > 0) value < exclusiveEnd else value > exclusiveEnd

                    while (canContinue(current)) {
                        yield(current)
                        val nextIndex = try {
                            checkedIndexIncrement(index)
                        } catch (e: ArithmeticException) {
                            throw IllegalArgumentException(
                                "Indexed temporal step arithmetic overflow: " +
                                        "temporalType=${first::class.qualifiedName}",
                                e,
                            )
                        }
                        when (val result = candidateOrBoundary(first, nextIndex, stepModel)) {
                            is CandidateResult.TemporalOverflow -> break
                            is CandidateResult.Value -> {
                                val next = result.value
                                require(
                                    if (stepModel.direction > 0) next > current else next < current
                                ) {
                                    "temporal step did not progress during iteration: " +
                                            "temporalType=${first::class.qualifiedName}"
                                }
                                current = next
                                index = nextIndex
                            }
                        }
                    }
                }
            }
        }
    }

    override fun equals(other: Any?): Boolean = when (other) {
        is TemporalOpenedProgression<*> ->
            (isEmpty() && other.isEmpty()) ||
                    (first == other.first && exclusiveEnd == other.exclusiveEnd && step == other.step)

        else                            -> false
    }

    override fun hashCode(): Int = if (isEmpty()) -1 else hashOf(first, exclusiveEnd, step)

    @Suppress("unused")
    private fun readObject(input: ObjectInputStream) {
        try {
            input.defaultReadObject()

            val restoredFirst = requireNotNull(first) { "first must not be null" }
            val restoredExclusiveEnd = requireNotNull(exclusiveEnd) { "exclusiveEnd must not be null" }
            val restoredStep = requireNotNull(step) { "step must not be null" }
            val restoredModel = classifyTemporalProgressionStep(restoredStep)
            validateStepCompatibility(restoredFirst, restoredModel)
            if (restoredFirst != restoredExclusiveEnd) {
                require(
                    if (restoredModel.direction > 0) restoredFirst <= restoredExclusiveEnd
                    else restoredFirst >= restoredExclusiveEnd
                ) { "serialized opened temporal progression has an invalid direction" }

                val firstCandidate = validateFirstCandidate(restoredFirst, restoredModel)
                require(
                    if (restoredModel.direction > 0) firstCandidate > restoredFirst
                    else firstCandidate < restoredFirst
                ) { "serialized opened temporal progression does not advance" }
            }
            openedProgressionStep = restoredModel
        } catch (e: InvalidObjectException) {
            throw e
        } catch (e: Exception) {
            throw InvalidObjectException("Invalid serialized opened temporal progression").also { it.initCause(e) }
        }
    }
}
