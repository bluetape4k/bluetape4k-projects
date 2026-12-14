package io.bluetape4k.javatimes.range

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEmpty
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeFalse
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.assertions.shouldHaveSize
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertTimeoutPreemptively
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InvalidObjectException
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.time.LocalDate
import java.time.Duration
import java.time.Period

class LocalDateRangeFeatureTest {

    @Test
    fun `closed named factory defaults to one day and contains an interval`() {
        val start = LocalDate.of(2024, 1, 1)
        val end = LocalDate.of(2024, 1, 3)
        val range = localDateClosedRangeOf(start, end)

        range.start shouldBeEqualTo start
        range.endInclusive shouldBeEqualTo end
        range.step shouldBeEqualTo Period.ofDays(1)
        range.contains(LocalDate.of(2024, 1, 2)).shouldBeTrue()
        range.toList() shouldBeEqualTo listOf(start, start.plusDays(1), end)
    }

    @Test
    fun `closed explicit month step uses indexed calendar semantics`() {
        val range = localDateClosedRangeOf(
            LocalDate.of(2024, 1, 31),
            LocalDate.of(2024, 4, 30),
            Period.ofMonths(1),
        )

        range.endInclusive shouldBeEqualTo LocalDate.of(2024, 4, 30)
        range.contains(LocalDate.of(2024, 2, 28)).shouldBeTrue()
        range.toList() shouldBeEqualTo listOf(
            LocalDate.of(2024, 1, 31),
            LocalDate.of(2024, 2, 29),
            LocalDate.of(2024, 3, 31),
            LocalDate.of(2024, 4, 30),
        )
    }

    @Test
    fun `closed contains follows the reachable progression interval`() {
        val range = localDateClosedRangeOf(
            LocalDate.of(2024, 1, 31),
            LocalDate.of(2024, 3, 15),
            Period.ofMonths(1),
        )

        range.endInclusive shouldBeEqualTo LocalDate.of(2024, 2, 29)
        range.contains(LocalDate.of(2024, 2, 15)).shouldBeTrue()
        range.contains(LocalDate.of(2024, 3, 1)).shouldBeFalse()
    }

    @Test
    fun `opened named factory excludes the endpoint`() {
        val start = LocalDate.of(2024, 1, 1)
        val endExclusive = LocalDate.of(2024, 1, 4)
        val range = localDateOpenedRangeOf(start, endExclusive)

        range.start shouldBeEqualTo start
        range.endExclusive shouldBeEqualTo endExclusive
        range.step shouldBeEqualTo Period.ofDays(1)
        range.contains(start).shouldBeTrue()
        range.contains(endExclusive).shouldBeFalse()
        range.toList() shouldBeEqualTo listOf(start, start.plusDays(1), start.plusDays(2))
    }

    @Test
    fun `constructors preserve singleton and empty boundary contracts`() {
        LocalDateClosedRange(
            LocalDate.of(2024, 1, 1),
            LocalDate.of(2024, 1, 1),
            Period.ofDays(1),
        ).toList() shouldHaveSize 1

        LocalDateOpenedRange(
            LocalDate.of(2024, 1, 1),
            LocalDate.of(2024, 1, 1),
            Period.ofDays(1),
        ).shouldBeEmpty()
    }

    @Test
    fun `local date ranges are forward only and require a single positive period`() {
        assertFailsWith<IllegalArgumentException> {
            localDateClosedRangeOf(LocalDate.of(2024, 1, 2), LocalDate.of(2024, 1, 1))
        }
        assertFailsWith<IllegalArgumentException> {
            localDateOpenedRangeOf(LocalDate.of(2024, 1, 2), LocalDate.of(2024, 1, 1))
        }
        assertFailsWith<IllegalArgumentException> {
            localDateClosedRangeOf(
                LocalDate.of(2024, 1, 1),
                LocalDate.of(2024, 1, 3),
                Period.ofDays(-1),
            )
        }
        assertFailsWith<IllegalArgumentException> {
            localDateOpenedRangeOf(
                LocalDate.of(2024, 1, 1),
                LocalDate.of(2024, 1, 3),
                Period.ofMonths(1).plusDays(1),
            )
        }
    }

    @Test
    fun `serialization proxy preserves cold and warm local date ranges`() {
        val coldClosed = localDateClosedRangeOf(
            LocalDate.of(2024, 1, 31),
            LocalDate.of(2024, 4, 30),
            Period.ofMonths(1),
        )
        val warmClosed = localDateClosedRangeOf(
            LocalDate.of(2024, 1, 31),
            LocalDate.of(2024, 4, 30),
            Period.ofMonths(1),
        )
        warmClosed.last
        val coldOpened = localDateOpenedRangeOf(
            LocalDate.of(2024, 1, 31),
            LocalDate.of(2024, 5, 1),
            Period.ofMonths(1),
        )
        val warmOpened = localDateOpenedRangeOf(
            LocalDate.of(2024, 1, 31),
            LocalDate.of(2024, 5, 1),
            Period.ofMonths(1),
        )
        warmOpened.last

        val restoredColdClosed = roundTrip(coldClosed)
        val restoredWarmClosed = roundTrip(warmClosed)
        val restoredColdOpened = roundTrip(coldOpened)
        val restoredWarmOpened = roundTrip(warmOpened)

        restoredColdClosed.toList() shouldBeEqualTo coldClosed.toList()
        restoredWarmClosed.toList() shouldBeEqualTo warmClosed.toList()
        restoredColdOpened.toList() shouldBeEqualTo coldOpened.toList()
        restoredWarmOpened.toList() shouldBeEqualTo warmOpened.toList()
        restoredColdClosed.endInclusive shouldBeEqualTo coldClosed.endInclusive
        restoredWarmClosed.endInclusive shouldBeEqualTo warmClosed.endInclusive
        restoredColdOpened.endExclusive shouldBeEqualTo coldOpened.endExclusive
        restoredWarmOpened.endExclusive shouldBeEqualTo warmOpened.endExclusive
    }

    @Test
    fun `min and max singleton boundaries do not calculate a next candidate`() {
        localDateClosedRangeOf(LocalDate.MIN, LocalDate.MIN).toList() shouldBeEqualTo listOf(LocalDate.MIN)
        localDateClosedRangeOf(LocalDate.MAX, LocalDate.MAX).toList() shouldBeEqualTo listOf(LocalDate.MAX)
        localDateOpenedRangeOf(LocalDate.MIN, LocalDate.MIN).shouldBeEmpty()
        localDateOpenedRangeOf(LocalDate.MAX, LocalDate.MAX).shouldBeEmpty()
    }

    @Test
    fun `serialization proxy rejects null and invalid period invariants`() {
        assertFailsWith<InvalidObjectException> {
            roundTrip(closedProxy(null, LocalDate.of(2024, 1, 2), Period.ofDays(1)))
        }
        assertFailsWith<InvalidObjectException> {
            roundTrip(closedProxy(LocalDate.of(2024, 1, 1), LocalDate.of(2024, 1, 2), Period.ZERO))
        }
        assertFailsWith<InvalidObjectException> {
            roundTrip(
                closedProxy(
                    LocalDate.of(2024, 1, 1),
                    LocalDate.of(2024, 1, 2),
                    Period.ofMonths(1).plusDays(1),
                )
            )
        }
        assertFailsWith<InvalidObjectException> {
            roundTrip(
                closedProxy(
                    LocalDate.of(2024, 1, 1),
                    LocalDate.of(2024, 1, 2),
                    Period.ofDays(-1),
                )
            )
        }
    }

    @Test
    fun `bounded min max smoke stays lazy and indexed`() {
        assertTimeoutPreemptively(Duration.ofSeconds(1)) {
            localDateClosedRangeOf(LocalDate.MIN, LocalDate.MAX)
                .sequence()
                .take(1)
                .toList() shouldBeEqualTo listOf(LocalDate.MIN)
            localDateOpenedRangeOf(LocalDate.MIN, LocalDate.MAX)
                .sequence()
                .take(1)
                .toList() shouldBeEqualTo listOf(LocalDate.MIN)

            val progression = localDateClosedRangeOf(LocalDate.MIN, LocalDate.MAX, Period.ofYears(1))
            repeat(100) { progression.last }
            repeat(100) { progression.sequence().take(1).toList() }
        }
    }

    private fun closedProxy(start: LocalDate?, endInclusive: LocalDate?, step: Period?): Any {
        val proxyClass = Class.forName(
            "io.bluetape4k.javatimes.range.LocalDateClosedRangeSerializationProxy"
        )
        val constructor = proxyClass.getDeclaredConstructor(
            LocalDate::class.java,
            LocalDate::class.java,
            Period::class.java,
        )
        constructor.isAccessible = true
        return constructor.newInstance(start, endInclusive, step)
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
