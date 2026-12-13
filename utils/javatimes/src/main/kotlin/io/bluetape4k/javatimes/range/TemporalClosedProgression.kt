package io.bluetape4k.javatimes.range

import io.bluetape4k.logging.KLogging
import io.bluetape4k.support.hashOf
import java.io.InvalidObjectException
import java.io.ObjectInputStream
import java.io.Serializable
import java.time.DateTimeException
import java.time.temporal.Temporal
import java.time.temporal.TemporalAmount

/**
 * [TemporalClosedProgression] 인스턴스를 생성합니다.
 *
 * ```kotlin
 * val start = LocalDateTime.of(2024, 1, 1, 0, 0)
 * val end = LocalDateTime.of(2024, 1, 10, 0, 0)
 * val progression = temporalClosedProgressionOf(start, end, Duration.ofDays(1))
 * val list = progression.toList() // 10개 요소 (1일~10일 포함)
 * ```
 *
 * @param start T
 * @param endInclusive T
 * @param step TemporalAmount
 * @return TemporalClosedProgression<T>
 */
fun <T> temporalClosedProgressionOf(
    start: T,
    endInclusive: T,
    step: TemporalAmount,
): TemporalClosedProgression<T> where T: Temporal, T: Comparable<T> {
    return TemporalClosedProgression.fromClosedRange(start, endInclusive, step)
}

/**
 * [Temporal] 의 범위를 나타내지만, 마지막 요소를 포함한 Closed Range를 표현합니다. `( min <= x <= max )` 와 같습니다.
 *
 * ```kotlin
 * val start = LocalDateTime.of(2024, 1, 1, 0, 0)
 * val end = LocalDateTime.of(2024, 1, 3, 0, 0)
 * val progression = TemporalClosedProgression.fromClosedRange(start, end, Duration.ofDays(1))
 * progression.toList() // [2024-01-01, 2024-01-02, 2024-01-03]
 * ```
 */
open class TemporalClosedProgression<T> protected constructor(
    start: T,
    private val endInclusive: T,
    val step: TemporalAmount,
): Iterable<T>, Serializable where T: Temporal, T: Comparable<T> {

    companion object: KLogging() {
        @JvmStatic
        fun <T> fromClosedRange(
            start: T,
            endInclusive: T,
            step: TemporalAmount,
        ): TemporalClosedProgression<T> where T: Temporal, T: Comparable<T> {
            return TemporalClosedProgression(start, endInclusive, step)
        }
    }

    val first: T = start

    @Transient
    private lateinit var progressionStep: TemporalProgressionStep

    @Transient
    @Volatile
    private var lastInitialized: Boolean = false

    @Transient
    @Volatile
    private var lastCache: T? = null

    init {
        progressionStep = classifyTemporalProgressionStep(step)
        validateStepCompatibility(first, progressionStep)

        if (first != endInclusive) {
            require(
                if (progressionStep.direction > 0) first <= endInclusive else first >= endInclusive
            ) {
                "start[$first]..endInclusive[$endInclusive]와 temporal step type[${step.javaClass.name}]이 잘못되었습니다."
            }

            val firstCandidate = validateFirstCandidate(first, progressionStep)
            require(
                if (progressionStep.direction > 0) firstCandidate > first else firstCandidate < first
            ) {
                "temporal step did not progress from start: temporalType=${first::class.qualifiedName}"
            }
        }
    }

    open val last: T
        get() {
            if (lastInitialized) return lastCache!!

            synchronized(this) {
                if (!lastInitialized) {
                    lastCache = calculateLast()
                    lastInitialized = true
                }
                return lastCache!!
            }
        }

    private fun calculateLast(): T = when (val stepModel = progressionStep) {
        is TemporalProgressionStep.DurationStep ->
            if (first == endInclusive) first
            else getProgressionLastElement(first, endInclusive, stepModel.duration.toMillis())

        is TemporalProgressionStep.PeriodStep ->
            getPeriodProgressionLastElement(first, endInclusive, stepModel)
    }

    /**
     * 진행이 비어있는지 여부를 반환합니다.
     *
     * ```kotlin
     * val progression = TemporalClosedProgression.fromClosedRange(
     *     LocalDateTime.of(2024, 1, 1, 0, 0),
     *     LocalDateTime.of(2024, 1, 1, 0, 0),
     *     Duration.ofDays(1)
     * )
     * progression.isEmpty() // false (시작==끝이면 하나의 요소)
     * ```
     */
    open fun isEmpty(): Boolean =
        if (progressionStep.direction > 0) first > last else first < last

    /**
     * 진행을 [Sequence]로 변환합니다.
     *
     * ```kotlin
     * val progression = temporalClosedProgressionOf(
     *     LocalDateTime.of(2024, 1, 1, 0, 0),
     *     LocalDateTime.of(2024, 1, 3, 0, 0),
     *     Duration.ofDays(1)
     * )
     * progression.sequence().toList() // [2024-01-01, 2024-01-02, 2024-01-03]
     * ```
     */
    @Suppress("UNCHECKED_CAST")
    open fun sequence(): Sequence<T> {
        val stepModel = progressionStep
        val boundary = endInclusive
        return sequence seq@{
            when (stepModel) {
                is TemporalProgressionStep.DurationStep -> {
                    @Suppress("UNCHECKED_CAST")
                    var current = first
                    fun canContinue(value: T): Boolean =
                        if (stepModel.direction > 0) value <= boundary else value >= boundary

                    while (canContinue(current)) {
                        yield(current)
                        if (current == boundary) break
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
                        if (stepModel.direction > 0) value <= boundary else value >= boundary

                    while (canContinue(current)) {
                        yield(current)
                        if (current == boundary) break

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

    override fun iterator(): Iterator<T> = sequence().iterator()

    override fun equals(other: Any?): Boolean = when (other) {
        is TemporalClosedProgression<*> -> (isEmpty() && other.isEmpty()) ||
                (first == other.first && last == other.last && step == other.step)

        else                            -> false
    }

    override fun hashCode(): Int = if (isEmpty()) -1 else hashOf(first, last, step)

    override fun toString(): String = "$first..$last step ${progressionStep.amount}"

    @Suppress("unused")
    private fun readObject(input: ObjectInputStream) {
        try {
            input.defaultReadObject()

            val restoredFirst = requireNotNull(first) { "first must not be null" }
            val restoredEnd = requireNotNull(endInclusive) { "endInclusive must not be null" }
            val restoredStep = requireNotNull(step) { "step must not be null" }
            val restoredModel = classifyTemporalProgressionStep(restoredStep)
            validateStepCompatibility(restoredFirst, restoredModel)
            if (restoredFirst != restoredEnd) {
                require(
                    if (restoredModel.direction > 0) restoredFirst <= restoredEnd
                    else restoredFirst >= restoredEnd
                ) { "serialized temporal progression has an invalid direction" }
                val firstCandidate = validateFirstCandidate(restoredFirst, restoredModel)
                require(
                    if (restoredModel.direction > 0) firstCandidate > restoredFirst
                    else firstCandidate < restoredFirst
                ) { "serialized temporal progression does not advance" }
            }
            progressionStep = restoredModel
            lastCache = null
            lastInitialized = false
        } catch (e: InvalidObjectException) {
            throw e
        } catch (e: Exception) {
            throw InvalidObjectException("Invalid serialized temporal progression").also { it.initCause(e) }
        }
    }
}
