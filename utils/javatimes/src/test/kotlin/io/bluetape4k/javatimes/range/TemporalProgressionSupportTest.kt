package io.bluetape4k.javatimes.range

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import org.junit.jupiter.api.Test
import java.time.DateTimeException
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.Period
import java.time.temporal.Temporal
import java.time.temporal.TemporalAmount
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalUnit

class TemporalProgressionSupportTest {

    @Test
    fun `period classification rejects zero and mixed units`() {
        assertFailsWith<IllegalArgumentException> {
            classifyTemporalProgressionStep(Period.ZERO)
        }
        assertFailsWith<IllegalArgumentException> {
            classifyTemporalProgressionStep(Period.ofMonths(1).plusDays(1))
        }
        assertFailsWith<IllegalArgumentException> {
            classifyTemporalProgressionStep(Period.ofMonths(1).plusDays(-1))
        }

        val weeks = classifyTemporalProgressionStep(Period.ofWeeks(1)) as TemporalProgressionStep.PeriodStep
        weeks.unit shouldBeEqualTo ChronoUnit.DAYS
        weeks.unitAmount shouldBeEqualTo 7L
    }

    @Test
    fun `duration and period expose their direction without conversion`() {
        val positiveDuration = classifyTemporalProgressionStep(Duration.ofDays(1))
        val negativeDuration = classifyTemporalProgressionStep(Duration.ofDays(-1))
        val positivePeriod = classifyTemporalProgressionStep(Period.ofMonths(1))

        positiveDuration.direction shouldBeEqualTo 1
        negativeDuration.direction shouldBeEqualTo -1
        positivePeriod.direction shouldBeEqualTo 1
    }

    @Test
    fun `checked arithmetic preserves overflow`() {
        assertFailsWith<ArithmeticException> {
            checkedIndexIncrement(Long.MAX_VALUE)
        }
        assertFailsWith<ArithmeticException> {
            checkedUnitIndex(Long.MAX_VALUE, 2L)
        }
    }

    @Test
    fun `indexed candidate uses the start based calendar calculation`() {
        val step = classifyTemporalProgressionStep(Period.ofMonths(1)) as TemporalProgressionStep.PeriodStep

        indexedTemporalCandidate(LocalDate.of(2024, 1, 31), 0L, step) shouldBeEqualTo LocalDate.of(2024, 1, 31)
        indexedTemporalCandidate(LocalDate.of(2024, 1, 31), 1L, step) shouldBeEqualTo LocalDate.of(2024, 2, 29)
        indexedTemporalCandidate(LocalDate.of(2024, 1, 31), 2L, step) shouldBeEqualTo LocalDate.of(2024, 3, 31)
    }

    @Test
    fun `candidate boundary preserves temporal overflow cause`() {
        val step = classifyTemporalProgressionStep(Period.ofDays(1)) as TemporalProgressionStep.PeriodStep
        val result = candidateOrBoundary(LocalDate.MAX, 1L, step)

        val overflow = result as CandidateResult.TemporalOverflow
        overflow.cause::class shouldBeEqualTo DateTimeException::class
    }

    @Test
    fun `capability validation rejects unsupported singleton combinations`() {
        val durationStep = classifyTemporalProgressionStep(Duration.ofDays(1))
        assertFailsWith<IllegalArgumentException> {
            validateStepCompatibility(LocalDate.MIN, durationStep)
        }

        val monthStep = classifyTemporalProgressionStep(Period.ofMonths(1))
        assertFailsWith<IllegalArgumentException> {
            validateStepCompatibility(Instant.EPOCH, monthStep)
        }
    }

    @Test
    fun `custom temporal amount is rejected without callbacks`() {
        val amount = ThrowingTemporalAmount()

        assertFailsWith<IllegalArgumentException> {
            classifyTemporalProgressionStep(amount)
        }

        amount.callbackCount shouldBeEqualTo 0
    }

    private class ThrowingTemporalAmount: TemporalAmount {
        var callbackCount: Int = 0

        private fun fail(): Nothing {
            callbackCount++
            error("TemporalAmount callback must not be invoked")
        }

        override fun get(unit: TemporalUnit): Long = fail()
        override fun getUnits(): List<TemporalUnit> = fail()
        override fun addTo(temporal: Temporal): Temporal = fail()
        override fun subtractFrom(temporal: Temporal): Temporal = fail()
        override fun toString(): String = fail()
    }
}
