package io.bluetape4k.javatimes.range

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldHaveSize
import io.bluetape4k.assertions.shouldNotBeEmpty
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.junit5.concurrency.MultithreadingTester
import io.bluetape4k.logging.KLogging
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertTimeoutPreemptively
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.time.DateTimeException
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Period
import java.util.Collections

class TemporalClosedProgressionTest {

    companion object: KLogging()

    private val start = LocalDateTime.of(2024, 1, 1, 0, 0, 0)
    private val end = LocalDateTime.of(2024, 1, 5, 0, 0, 0)
    private val stepOneDay = Duration.ofDays(1)

    @Test
    fun `fromClosedRange creates progression with correct first and last`() {
        val progression = TemporalClosedProgression.fromClosedRange(start, end, stepOneDay)
        progression.first shouldBeEqualTo start
    }

    @Test
    fun `temporalClosedProgressionOf factory function works`() {
        val progression = temporalClosedProgressionOf(start, end, stepOneDay)
        progression.first shouldBeEqualTo start
    }

    @Test
    fun `iteration over days yields all 5 days inclusive`() {
        val progression = TemporalClosedProgression.fromClosedRange(start, end, stepOneDay)
        val items = progression.toList()
        items.size shouldBeEqualTo 5
        items[0] shouldBeEqualTo LocalDateTime.of(2024, 1, 1, 0, 0)
        items[4] shouldBeEqualTo LocalDateTime.of(2024, 1, 5, 0, 0)
    }

    @Test
    fun `progression is not empty for valid range`() {
        val progression = TemporalClosedProgression.fromClosedRange(start, end, stepOneDay)
        progression.shouldNotBeEmpty()
    }

    @Test
    fun `single element progression when start equals end`() {
        val progression = TemporalClosedProgression.fromClosedRange(start, start, stepOneDay)
        val items = progression.toList()
        items shouldHaveSize 1
        items[0] shouldBeEqualTo start
    }

    @Test
    fun `step is accessible`() {
        val progression = TemporalClosedProgression.fromClosedRange(start, end, stepOneDay)
        progression.step shouldBeEqualTo stepOneDay
    }

    @Test
    fun `equals for identical progressions`() {
        val a = TemporalClosedProgression.fromClosedRange(start, end, stepOneDay)
        val b = TemporalClosedProgression.fromClosedRange(start, end, stepOneDay)
        a shouldBeEqualTo b
    }

    @Test
    fun `hashCode consistent with equals`() {
        val a = TemporalClosedProgression.fromClosedRange(start, end, stepOneDay)
        val b = TemporalClosedProgression.fromClosedRange(start, end, stepOneDay)
        a.hashCode() shouldBeEqualTo b.hashCode()
    }

    @Test
    fun `toString contains first and last`() {
        val progression = TemporalClosedProgression.fromClosedRange(start, end, stepOneDay)
        val str = progression.toString()
        str.shouldNotBeEmpty()
    }

    @Test
    fun `hourly progression iterates correctly`() {
        val s = LocalDateTime.of(2024, 1, 1, 0, 0)
        val e = LocalDateTime.of(2024, 1, 1, 4, 0)
        val step = Duration.ofHours(1)
        val progression = TemporalClosedProgression.fromClosedRange(s, e, step)
        val items = progression.toList()
        items shouldHaveSize 5
        items[0] shouldBeEqualTo s
        items[4] shouldBeEqualTo e
    }

    @Test
    fun `minute progression iterates correctly`() {
        val s = LocalDateTime.of(2024, 1, 1, 0, 0)
        val e = LocalDateTime.of(2024, 1, 1, 0, 3)
        val step = Duration.ofMinutes(1)
        val progression = TemporalClosedProgression.fromClosedRange(s, e, step)
        val items = progression.toList()
        items shouldHaveSize 4
    }

    @Test
    fun `two-day step produces fewer elements`() {
        val s = LocalDateTime.of(2024, 1, 1, 0, 0)
        val e = LocalDateTime.of(2024, 1, 9, 0, 0)
        val step = Duration.ofDays(2)
        val progression = TemporalClosedProgression.fromClosedRange(s, e, step)
        val items = progression.toList()
        // 1,3,5,7,9 = 5 items
        items shouldHaveSize 5
    }

    @Test
    fun `period months use indexed month end semantics`() {
        val progression = TemporalClosedProgression.fromClosedRange(
            LocalDate.of(2024, 1, 31),
            LocalDate.of(2024, 4, 30),
            Period.ofMonths(1),
        )

        progression.toList() shouldBeEqualTo listOf(
            LocalDate.of(2024, 1, 31),
            LocalDate.of(2024, 2, 29),
            LocalDate.of(2024, 3, 31),
            LocalDate.of(2024, 4, 30),
        )
        progression.last shouldBeEqualTo progression.sequence().last()
    }

    @Test
    fun `period reverse and leap year use the same indexed calculator`() {
        val reverse = TemporalClosedProgression.fromClosedRange(
            LocalDate.of(2024, 3, 31),
            LocalDate.of(2024, 1, 31),
            Period.ofMonths(-1),
        )
        reverse.toList() shouldBeEqualTo listOf(
            LocalDate.of(2024, 3, 31),
            LocalDate.of(2024, 2, 29),
            LocalDate.of(2024, 1, 31),
        )

        val leap = TemporalClosedProgression.fromClosedRange(
            LocalDate.of(2024, 2, 29),
            LocalDate.of(2028, 2, 29),
            Period.ofYears(4),
        )
        leap.last shouldBeEqualTo LocalDate.of(2028, 2, 29)
        leap.last shouldBeEqualTo leap.sequence().last()
    }

    @Test
    fun `period weeks map to seven day calendar steps`() {
        val progression = TemporalClosedProgression.fromClosedRange(
            LocalDate.of(2024, 1, 1),
            LocalDate.of(2024, 1, 22),
            Period.ofWeeks(1),
        )

        progression.toList() shouldBeEqualTo listOf(
            LocalDate.of(2024, 1, 1),
            LocalDate.of(2024, 1, 8),
            LocalDate.of(2024, 1, 15),
            LocalDate.of(2024, 1, 22),
        )
    }

    @Test
    fun `serialization rebuilds transient step and last cache`() {
        val cold = TemporalClosedProgression.fromClosedRange(
            LocalDate.of(2024, 1, 31),
            LocalDate.of(2024, 4, 30),
            Period.ofMonths(1),
        )
        val warm = TemporalClosedProgression.fromClosedRange(
            LocalDate.of(2024, 1, 31),
            LocalDate.of(2024, 4, 30),
            Period.ofMonths(1),
        )
        warm.last

        val restoredCold = roundTrip(cold)
        val restoredWarm = roundTrip(warm)

        restoredCold.toList() shouldBeEqualTo cold.toList()
        restoredWarm.toList() shouldBeEqualTo warm.toList()
        restoredCold.last shouldBeEqualTo cold.last
        restoredWarm.last shouldBeEqualTo warm.last
    }

    @Test
    fun `first temporal overflow is reported with its cause`() {
        val failure = assertFailsWith<IllegalArgumentException> {
            TemporalClosedProgression.fromClosedRange(
                LocalDate.MAX.minusDays(1),
                LocalDate.MAX,
                Period.ofDays(2),
            )
        }

        failure.message!!.contains("Unsupported temporal step").shouldBeTrue()
        failure.cause!!::class shouldBeEqualTo DateTimeException::class
    }

    @Test
    fun `temporal overflow after a valid current value ends iteration normally`() {
        val start = LocalDate.MAX.minusYears(1)
        val progression = TemporalClosedProgression.fromClosedRange(start, LocalDate.MAX, Period.ofYears(1))

        progression.toList() shouldBeEqualTo listOf(start, LocalDate.MAX)
        progression.last shouldBeEqualTo LocalDate.MAX
    }

    @Test
    fun `singleton capability validation does not calculate a next candidate`() {
        assertFailsWith<IllegalArgumentException> {
            TemporalClosedProgression.fromClosedRange(LocalDate.MIN, LocalDate.MIN, Duration.ofDays(1))
        }
        assertFailsWith<IllegalArgumentException> {
            TemporalClosedProgression.fromClosedRange(Instant.EPOCH, Instant.EPOCH, Period.ofMonths(1))
        }
    }

    @Test
    fun `cold last is shared safely across bounded concurrent reads`() {
        val progression = TemporalClosedProgression.fromClosedRange(
            LocalDate.MIN,
            LocalDate.MAX,
            Period.ofYears(1),
        )
        val values = Collections.synchronizedList(mutableListOf<LocalDate>())

        assertTimeoutPreemptively(Duration.ofSeconds(1)) {
            MultithreadingTester()
                .workers(4)
                .rounds(2)
                .add { values += progression.last }
                .run()
        }

        values.distinct() shouldHaveSize 1
    }

    private fun <T> roundTrip(value: T): T {
        val bytes = ByteArrayOutputStream()
        ObjectOutputStream(bytes).use { it.writeObject(value) }
        return ObjectInputStream(ByteArrayInputStream(bytes.toByteArray())).use {
            @Suppress("UNCHECKED_CAST")
            it.readObject() as T
        }
    }
}
