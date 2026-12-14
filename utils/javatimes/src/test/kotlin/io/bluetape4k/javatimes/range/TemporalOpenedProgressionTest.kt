package io.bluetape4k.javatimes.range

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEmpty
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeFalse
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.assertions.shouldContain
import io.bluetape4k.assertions.shouldHaveSize
import io.bluetape4k.assertions.shouldNotBeEqualTo
import io.bluetape4k.assertions.shouldNotContain
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InvalidObjectException
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.time.DateTimeException
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Period
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.Temporal
import java.time.temporal.TemporalAmount
import java.time.temporal.TemporalUnit

class TemporalOpenedProgressionTest {

    private val start = LocalDateTime.of(2024, 1, 1, 0, 0)

    @Test
    fun `iteration and contains use the exclusive boundary`() {
        val endExclusive = start.plusDays(4)
        val progression = TemporalOpenedProgression.fromOpendRange(
            start,
            endExclusive,
            Duration.ofDays(2)
        )

        progression.toList() shouldBeEqualTo listOf(start, start.plusDays(2))
        progression.contains(start.plusDays(2)).shouldBeTrue()
        progression.contains(endExclusive).shouldBeFalse()
    }

    @Test
    fun `equal start and exclusive end create an empty progression`() {
        val progression = TemporalOpenedProgression.fromOpendRange(start, start, Duration.ofDays(1))
        progression.shouldBeEmpty()
    }

    @Test
    fun `different exclusive endpoints are not equal when last is the same`() {
        val firstEndExclusive = start.plusDays(3)
        val secondEndExclusive = start.plusDays(3).plusHours(12)
        val first = TemporalOpenedProgression.fromOpendRange(
            start,
            firstEndExclusive,
            Duration.ofDays(2)
        )
        val second = TemporalOpenedProgression.fromOpendRange(
            start,
            secondEndExclusive,
            Duration.ofDays(2)
        )

        first.last shouldBeEqualTo second.last
        first shouldNotBeEqualTo second
        first.hashCode() shouldNotBeEqualTo second.hashCode()
    }

    @Test
    fun `same exclusive boundary and step have equal hashes`() {
        val endExclusive = start.plusDays(4)
        val first = TemporalOpenedProgression.fromOpendRange(start, endExclusive, Duration.ofDays(2))
        val second = TemporalOpenedProgression.fromOpendRange(start, endExclusive, Duration.ofDays(2))

        first shouldBeEqualTo second
        first.hashCode() shouldBeEqualTo second.hashCode()
        setOf(first, second) shouldHaveSize 1
    }

    @Test
    fun `reverse progression includes values before the exclusive endpoint`() {
        val reverseStart = LocalDateTime.of(2024, 1, 5, 0, 0)
        val endExclusive = LocalDateTime.of(2024, 1, 1, 12, 0)
        val progression = TemporalOpenedProgression.fromOpendRange(
            reverseStart,
            endExclusive,
            Duration.ofDays(-2)
        )

        progression.toList() shouldBeEqualTo listOf(
            reverseStart,
            reverseStart.minusDays(2)
        )
        progression shouldNotContain endExclusive
    }

    @Test
    fun `period steps preserve the open boundary for date values`() {
        val dateStart = LocalDate.of(2024, 1, 1)
        val endExclusive = LocalDate.of(2024, 1, 6)
        val progression = TemporalOpenedProgression.fromOpendRange(
            dateStart,
            endExclusive,
            Period.ofDays(2)
        )

        progression.toList() shouldBeEqualTo listOf(
            dateStart,
            dateStart.plusDays(2),
            dateStart.plusDays(4)
        )
    }

    @Test
    fun `period open progression never reads the exclusive endpoint`() {
        val progression = TemporalOpenedProgression.fromOpendRange(
            LocalDate.of(2024, 1, 31),
            LocalDate.of(2024, 5, 1),
            Period.ofMonths(1),
        )

        progression.toList() shouldBeEqualTo listOf(
            LocalDate.of(2024, 1, 31),
            LocalDate.of(2024, 2, 29),
            LocalDate.of(2024, 3, 31),
            LocalDate.of(2024, 4, 30),
        )
    }

    @Test
    fun `zoned period and duration retain calendar versus elapsed semantics`() {
        val zone = ZoneId.of("America/New_York")
        val start = ZonedDateTime.of(2024, 3, 9, 12, 0, 0, 0, zone)
        val period = TemporalClosedProgression.fromClosedRange(
            start,
            start.plusDays(2),
            Period.ofDays(1),
        ).toList()
        val duration = TemporalClosedProgression.fromClosedRange(
            start,
            start.plusDays(2),
            Duration.ofDays(1),
        ).toList()

        period[1].hour shouldBeEqualTo 12
        duration[1].hour shouldBeEqualTo 13
    }

    @Test
    fun `unsupported period and custom amount fail before iteration`() {
        assertFailsWith<IllegalArgumentException> {
            TemporalClosedProgression.fromClosedRange(
                Instant.EPOCH,
                Instant.EPOCH.plusSeconds(1),
                Period.ofMonths(1),
            )
        }
        assertFailsWith<IllegalArgumentException> {
            TemporalClosedProgression.fromClosedRange(
                LocalDate.of(2024, 1, 1),
                LocalDate.of(2024, 1, 3),
                Duration.ofDays(1),
            )
        }

        val closedAmount = ThrowingTemporalAmount()
        assertFailsWith<IllegalArgumentException> {
            TemporalClosedProgression.fromClosedRange(
                LocalDateTime.of(2024, 1, 1, 0, 0),
                LocalDateTime.of(2024, 1, 3, 0, 0),
                closedAmount,
            )
        }
        closedAmount.invocationCount shouldBeEqualTo 0

        val openedAmount = ThrowingTemporalAmount()
        assertFailsWith<IllegalArgumentException> {
            TemporalOpenedProgression.fromOpendRange(
                LocalDateTime.of(2024, 1, 1, 0, 0),
                LocalDateTime.of(2024, 1, 3, 0, 0),
                openedAmount,
            )
        }
        openedAmount.invocationCount shouldBeEqualTo 0
    }

    @Test
    fun `singleton capability validation rejects unsupported combinations`() {
        assertFailsWith<IllegalArgumentException> {
            TemporalOpenedProgression.fromOpendRange(
                LocalDate.MIN,
                LocalDate.MIN,
                Duration.ofDays(1),
            )
        }
        assertFailsWith<IllegalArgumentException> {
            TemporalOpenedProgression.fromOpendRange(
                Instant.EPOCH,
                Instant.EPOCH,
                Period.ofMonths(1),
            )
        }
    }

    @Test
    fun `instant day period remains calendar compatible`() {
        val progression = TemporalOpenedProgression.fromOpendRange(
            Instant.EPOCH,
            Instant.EPOCH.plus(3, java.time.temporal.ChronoUnit.DAYS),
            Period.ofDays(1),
        )

        progression.toList() shouldBeEqualTo listOf(
            Instant.EPOCH,
            Instant.EPOCH.plus(1, java.time.temporal.ChronoUnit.DAYS),
            Instant.EPOCH.plus(2, java.time.temporal.ChronoUnit.DAYS),
        )
    }

    @Test
    fun `first temporal overflow in an opened progression preserves its cause`() {
        val failure = assertFailsWith<IllegalArgumentException> {
            TemporalOpenedProgression.fromOpendRange(
                LocalDate.MAX.minusDays(1),
                LocalDate.MAX,
                Period.ofDays(2),
            )
        }

        failure.message!!.contains("Unsupported temporal step").shouldBeTrue()
        failure.cause!!::class shouldBeEqualTo DateTimeException::class
    }

    @Test
    fun `serialization restores and validates the opened boundary`() {
        val original = TemporalOpenedProgression.fromOpendRange(
            start,
            start.plusDays(4),
            Duration.ofDays(2),
        )
        val restored = roundTrip(original)
        restored.toList() shouldBeEqualTo original.toList()

        val corrupted = TemporalOpenedProgression.fromOpendRange(
            start,
            start.plusDays(4),
            Duration.ofDays(2),
        )
        val exclusiveEnd = TemporalOpenedProgression::class.java.getDeclaredField("exclusiveEnd")
        exclusiveEnd.isAccessible = true
        exclusiveEnd.set(corrupted, null)

        val failure = assertFailsWith<InvalidObjectException> { roundTrip(corrupted) }
        failure.message!!.contains("Invalid serialized opened temporal progression").shouldBeTrue()
    }

    @Test
    fun `reverse opened period keeps the exclusive boundary`() {
        val progression = TemporalOpenedProgression.fromOpendRange(
            LocalDate.of(2024, 5, 31),
            LocalDate.of(2024, 1, 31),
            Period.ofMonths(-1),
        )

        progression.toList() shouldBeEqualTo listOf(
            LocalDate.of(2024, 5, 31),
            LocalDate.of(2024, 4, 30),
            LocalDate.of(2024, 3, 31),
            LocalDate.of(2024, 2, 29),
        )
    }

    @Test
    fun `zoned progression equality includes the chronology boundary`() {
        val zone = ZoneId.of("Asia/Seoul")
        val endExclusive = ZonedDateTime.of(2024, 1, 4, 0, 0, 0, 0, zone)
        val start = endExclusive.minusDays(3)
        val progression = TemporalOpenedProgression.fromOpendRange(start, endExclusive, Duration.ofDays(1))
        val equivalent = TemporalOpenedProgression.fromOpendRange(start, endExclusive, Duration.ofDays(1))

        progression shouldBeEqualTo equivalent
        progression.hashCode() shouldBeEqualTo equivalent.hashCode()
    }

    @Test
    fun `opened range retains a submillisecond exclusive boundary`() {
        val rangeStart = Instant.EPOCH
        val endExclusive = rangeStart.plusNanos(1_500_000)
        val range = TemporalOpenedRange.fromOpenedRange(rangeStart, endExclusive)

        range.endExclusive shouldBeEqualTo endExclusive
        range shouldContain rangeStart.plusMillis(1)
        range shouldNotContain endExclusive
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

private class ThrowingTemporalAmount: TemporalAmount {
    var invocationCount: Int = 0

    private fun fail(): Nothing {
        invocationCount++
        error("TemporalAmount callback must not be invoked")
    }

    override fun get(unit: TemporalUnit): Long = fail()
    override fun getUnits(): List<TemporalUnit> = fail()
    override fun addTo(temporal: Temporal): Temporal = fail()
    override fun subtractFrom(temporal: Temporal): Temporal = fail()
    override fun toString(): String = fail()
}
