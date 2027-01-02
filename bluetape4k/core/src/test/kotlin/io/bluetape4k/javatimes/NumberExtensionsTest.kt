package io.bluetape4k.javatimes

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeFalse
import io.bluetape4k.assertions.shouldBeIn
import io.bluetape4k.assertions.shouldBeLessThan
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.logging.KLogging
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.Month
import java.time.Period
import java.time.Year
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * [NumberExtensions.kt]에 대한 테스트
 */
class NumberExtensionsTest {

    companion object: KLogging()

    @Test
    fun `Int 주 단위 변환은 일수가 Int 범위를 넘더라도 정확하다`() {
        val limit = Int.MAX_VALUE / DaysPerWeek
        listOf(Int.MIN_VALUE, -limit - 1, -limit, -1, 0, 1, limit, limit + 1, Int.MAX_VALUE).forEach { weeks ->
            val expected = Duration.ofDays(7L * weeks)
            weeks.weeks() shouldBeEqualTo expected
            durationOfWeek(weeks) shouldBeEqualTo expected
            weeks.toLong().weeks() shouldBeEqualTo expected
        }
    }

    @Test
    fun `Long 주 단위 변환은 Duration의 양쪽 경계에서 초 단위 오버플로를 거부한다`() {
        val secondsPerWeek = Duration.ofDays(7).seconds
        val max = Long.MAX_VALUE / secondsPerWeek
        val min = Long.MIN_VALUE / secondsPerWeek

        max.weeks() shouldBeEqualTo Duration.ofSeconds(max * secondsPerWeek)
        min.weeks() shouldBeEqualTo Duration.ofSeconds(min * secondsPerWeek)
        assertFailsWith<ArithmeticException> { (max + 1).weeks() }
        assertFailsWith<ArithmeticException> { (min - 1).weeks() }
    }

    @Test
    fun `Long 곱셈이 작은 일수로 순환하는 경우에도 예외를 던진다`() {
        val wrapped = 2_635_249_153_387_078_803L
        listOf(wrapped, -wrapped, Long.MIN_VALUE, Long.MAX_VALUE).forEach { weeks ->
            assertFailsWith<ArithmeticException> { weeks.weeks() }
        }
    }

    @Test
    fun `todayInstant는 지정한 시간대에서 오늘의 시작을 반환한다`() {
        listOf(ZoneOffset.UTC, ZoneId.of("Asia/Seoul"), ZoneOffset.ofHours(-7)).forEach { zone ->
            val before = LocalDate.now(zone)
            val actual = todayInstant(zone)
            val after = LocalDate.now(zone)
            // 호출 중 날짜가 바뀌어도 두 날짜 중 하나의 시작이어야 한다.
            actual shouldBeIn listOf(before, after).map { it.atStartOfDay(zone).toInstant() }
        }
    }

    @Test
    fun `자정이 없는 상파울루의 하루는 현지 시각 01시에 시작한다`() {
        val zone = ZoneId.of("America/Sao_Paulo")
        val clock = Clock.fixed(Instant.parse("2018-11-04T12:00:00Z"), zone)

        clock.startOfToday() shouldBeEqualTo Instant.parse("2018-11-04T03:00:00Z")
    }

    @Test
    fun `UTC now 함수들은 UTC 기준으로 동작한다`() {
        nowOffsetDateTimeUtc().offset shouldBeEqualTo ZoneOffset.UTC
        nowOffsetTimeUtc().offset shouldBeEqualTo ZoneOffset.UTC
        nowZonedDateTimeUtc().zone shouldBeEqualTo ZoneOffset.UTC

        nowLocalDateUtc() shouldBeEqualTo nowLocalDate(ZoneOffset.UTC)
        nowLocalDateTimeUtc().toLocalDate() shouldBeEqualTo nowLocalDate(ZoneOffset.UTC)

        val diff = Duration.between(nowInstant(ZoneOffset.UTC), nowInstantUtc()).abs()
        diff shouldBeLessThan 1.seconds()
    }

    @Test
    fun `UTC today 함수들은 UTC 자정 기준으로 동작한다`() {
        todayInstantUtc() shouldBeEqualTo todayInstant(ZoneOffset.UTC)
        todayLocalDateUtc() shouldBeEqualTo todayLocalDate(ZoneOffset.UTC)
        todayLocalDateTimeUtc() shouldBeEqualTo todayLocalDateTime(ZoneOffset.UTC)
        todayOffsetDateTimeUtc() shouldBeEqualTo todayOffsetDateTime(ZoneOffset.UTC)
        todayZonedDateTimeUtc() shouldBeEqualTo todayZonedDateTime(ZoneOffset.UTC)

        todayLocalDateTimeUtc().toLocalTime() shouldBeEqualTo java.time.LocalTime.MIDNIGHT
        todayOffsetDateTimeUtc().toLocalTime() shouldBeEqualTo java.time.LocalTime.MIDNIGHT
        todayZonedDateTimeUtc().toLocalTime() shouldBeEqualTo java.time.LocalTime.MIDNIGHT
    }

    @Test
    fun `Int를 Duration으로 변환`() {
        1.nanos() shouldBeEqualTo Duration.ofNanos(1)
        10.micros() shouldBeEqualTo Duration.ofNanos(10_000)
        100.millis() shouldBeEqualTo Duration.ofMillis(100)
        5.seconds() shouldBeEqualTo Duration.ofSeconds(5)
        3.minutes() shouldBeEqualTo Duration.ofMinutes(3)
        2.hours() shouldBeEqualTo Duration.ofHours(2)
        1.days() shouldBeEqualTo Duration.ofDays(1)
        2.weeks() shouldBeEqualTo Duration.ofDays(14)
    }

    @Test
    fun `Long을 Duration으로 변환`() {
        1L.nanos() shouldBeEqualTo Duration.ofNanos(1)
        10L.micros() shouldBeEqualTo Duration.ofNanos(10_000)
        100L.millis() shouldBeEqualTo Duration.ofMillis(100)
        5L.seconds() shouldBeEqualTo Duration.ofSeconds(5)
        3L.minutes() shouldBeEqualTo Duration.ofMinutes(3)
        2L.hours() shouldBeEqualTo Duration.ofHours(2)
        1L.days() shouldBeEqualTo Duration.ofDays(1)
        2L.weeks() shouldBeEqualTo Duration.ofDays(14)
    }

    @Test
    fun `Int를 Period로 변환`() {
        1.dayPeriod() shouldBeEqualTo Period.ofDays(1)
        2.weekPeriod() shouldBeEqualTo Period.ofWeeks(2)
        3.monthPeriod() shouldBeEqualTo Period.ofMonths(3)
        1.quarterPeriod() shouldBeEqualTo Period.ofMonths(3)
        2.quarterPeriod() shouldBeEqualTo Period.ofMonths(6)
        1.yearPeriod() shouldBeEqualTo Period.ofYears(1)
    }

    @Test
    fun `Long을 Period로 변환`() {
        1L.dayPeriod() shouldBeEqualTo Period.ofDays(1)
        2L.weekPeriod() shouldBeEqualTo Period.ofWeeks(2)
        3L.monthPeriod() shouldBeEqualTo Period.ofMonths(3)
        1L.quarterPeriod() shouldBeEqualTo Period.ofMonths(3)
        2L.quarterPeriod() shouldBeEqualTo Period.ofMonths(6)
        1L.yearPeriod() shouldBeEqualTo Period.ofYears(1)
    }

    @Test
    fun `quarterPeriod는 월 환산 결과가 Int 범위를 넘으면 거부한다`() {
        val maxQuarter = Int.MAX_VALUE / 3
        val minQuarter = Int.MIN_VALUE / 3

        maxQuarter.quarterPeriod() shouldBeEqualTo Period.ofMonths(maxQuarter * 3)
        minQuarter.quarterPeriod() shouldBeEqualTo Period.ofMonths(minQuarter * 3)
        maxQuarter.toLong().quarterPeriod() shouldBeEqualTo Period.ofMonths(maxQuarter * 3)
        minQuarter.toLong().quarterPeriod() shouldBeEqualTo Period.ofMonths(minQuarter * 3)

        assertFailsWith<IllegalArgumentException> { (maxQuarter + 1).quarterPeriod() }
        assertFailsWith<IllegalArgumentException> { (minQuarter - 1).quarterPeriod() }
        assertFailsWith<IllegalArgumentException> { (maxQuarter.toLong() + 1).quarterPeriod() }
        assertFailsWith<IllegalArgumentException> { (minQuarter.toLong() - 1).quarterPeriod() }
    }

    @Test
    fun `millisToNanos 변환`() {
        1.millisToNanos() shouldBeEqualTo 1_000_000
        10.millisToNanos() shouldBeEqualTo 10_000_000
        1L.millisToNanos() shouldBeEqualTo 1_000_000
        10L.millisToNanos() shouldBeEqualTo 10_000_000
    }

    @Test
    fun `윤년 여부 확인`() {
        2020.isLeapYear().shouldBeTrue()
        2024.isLeapYear().shouldBeTrue()
        2000.isLeapYear().shouldBeTrue()

        2019.isLeapYear().shouldBeFalse()
        2021.isLeapYear().shouldBeFalse()
        1900.isLeapYear().shouldBeFalse()

        2020L.isLeapYear().shouldBeTrue()
        2021L.isLeapYear().shouldBeFalse()
    }

    @Test
    fun `Int와 Duration 연산자`() {
        val duration = 5.seconds()

        // Int * Duration
        (2 * duration) shouldBeEqualTo 10.seconds()

        // Duration * Int
        (duration * 3) shouldBeEqualTo 15.seconds()

        // Duration div Int
        (duration / 5) shouldBeEqualTo 1.seconds()
    }

    @Test
    fun `Long과 Duration 연산자`() {
        val duration = 5.seconds()

        // Long * Duration
        (2L * duration) shouldBeEqualTo 10.seconds()

        // Duration * Long
        (duration * 3L) shouldBeEqualTo 15.seconds()

        // Duration div Long
        (duration / 5L) shouldBeEqualTo 1.seconds()
    }

    @Test
    fun `Int와 Period 연산자`() {
        val period = Period.of(1, 2, 3)

        // Int * Period
        (2 * period) shouldBeEqualTo Period.of(2, 4, 6)

        // Period * Int
        (period * 3) shouldBeEqualTo Period.of(3, 6, 9)

        // Period div Int
        (period / 1) shouldBeEqualTo Period.of(1, 2, 3)
        val divided = Period.of(6, 9, 12) / 3
        divided shouldBeEqualTo Period.of(2, 3, 4)
    }

    @Test
    fun `Long과 Period 연산자`() {
        val period = Period.of(1, 2, 3)

        // Long * Period
        (2L * period) shouldBeEqualTo Period.of(2, 4, 6)

        // Period * Long
        (period * 3L) shouldBeEqualTo Period.of(3, 6, 9)

        // Period div Long
        val divided = Period.of(6, 9, 12) / 3L
        divided shouldBeEqualTo Period.of(2, 3, 4)
    }

    @Test
    fun `Long Period 변환은 Int 범위를 벗어난 값을 거부한다`() {
        val outOfIntRange = listOf(
            Int.MIN_VALUE.toLong() - 1,
            Int.MAX_VALUE.toLong() + 1,
            Long.MIN_VALUE,
            Long.MAX_VALUE,
        )

        outOfIntRange.forEach { value ->
            assertFailsWith<IllegalArgumentException> { value.dayPeriod() }
            assertFailsWith<IllegalArgumentException> { value.weekPeriod() }
            assertFailsWith<IllegalArgumentException> { value.monthPeriod() }
            assertFailsWith<IllegalArgumentException> { value.quarterPeriod() }
            assertFailsWith<IllegalArgumentException> { value.yearPeriod() }
        }
    }

    @Test
    fun `Long Period 연산자는 범위와 0 divisor를 검증한다`() {
        val period = Period.of(1, 2, 3)
        val tooLarge = Int.MAX_VALUE.toLong() + 1

        assertFailsWith<IllegalArgumentException> { Long.MAX_VALUE * period }
        assertFailsWith<IllegalArgumentException> { period * Long.MIN_VALUE }
        assertFailsWith<IllegalArgumentException> { period / tooLarge }
        assertFailsWith<IllegalArgumentException> { period / 4_294_967_296L }
        assertFailsWith<IllegalArgumentException> { period / 0L }

        (Period.of(6, 9, 12) / -3L) shouldBeEqualTo Period.of(-2, -3, -4)
    }

    @Test
    fun `Duration 구조 분해`() {
        val duration = Duration.ofSeconds(123, 456_789_012)
        val (seconds, nanos) = duration

        seconds shouldBeEqualTo 123L
        nanos shouldBeEqualTo 456_789_012
    }

    @Test
    fun `Period 구조 분해`() {
        val period = Period.of(1, 2, 3)
        val (years, months, days) = period

        years shouldBeEqualTo 1
        months shouldBeEqualTo 2
        days shouldBeEqualTo 3
    }

    @Test
    fun `Year 연산자`() {
        val year2020 = Year.of(2020)

        // Year + Month
        (year2020 + Month.JANUARY).year shouldBeEqualTo 2020
        (year2020 + Month.JANUARY).month shouldBeEqualTo Month.JANUARY

        // Year + MonthDay
        val monthDay = monthDayOf(3, 15)
        (year2020 + monthDay).year shouldBeEqualTo 2020
        (year2020 + monthDay).monthValue shouldBeEqualTo 3
        (year2020 + monthDay).dayOfMonth shouldBeEqualTo 15

        // Year + Int
        (year2020 + 1).value shouldBeEqualTo 2021

        // Year - Int
        (year2020 - 1).value shouldBeEqualTo 2019

        // Year.inc()
        var year = year2020
        (++year).value shouldBeEqualTo 2021

        // Year.dec()
        (--year).value shouldBeEqualTo 2020
    }

    @Test
    fun `Month 연산자`() {
        // Month + Int
        (Month.JANUARY + 1) shouldBeEqualTo Month.FEBRUARY
        (Month.DECEMBER + 1) shouldBeEqualTo Month.JANUARY

        // Month - Int
        (Month.FEBRUARY - 1) shouldBeEqualTo Month.JANUARY
        (Month.JANUARY - 1) shouldBeEqualTo Month.DECEMBER

        // Month.inc()
        var month = Month.JANUARY
        (++month) shouldBeEqualTo Month.FEBRUARY

        // Month.dec()
        (--month) shouldBeEqualTo Month.JANUARY
    }

    @Test
    fun `YearMonth 연산자`() {
        val ym = yearMonthOf(2020, Month.MARCH)

        // YearMonth + Year
        (ym + Year.of(2)).year shouldBeEqualTo 2022

        // YearMonth + Month
        (ym + Month.APRIL).monthValue shouldBeEqualTo 7
    }

    @Test
    fun `DayOfWeek 연산자`() {
        // DayOfWeek.inc()
        var day = DayOfWeek.MONDAY
        (++day) shouldBeEqualTo DayOfWeek.TUESDAY

        // DayOfWeek.dec()
        (--day) shouldBeEqualTo DayOfWeek.MONDAY
    }

    @Test
    fun `yearMonthOf 생성`() {
        yearMonthOf(2020, Month.JANUARY).year shouldBeEqualTo 2020
        yearMonthOf(2020, Month.JANUARY).month shouldBeEqualTo Month.JANUARY

        yearMonthOf(2020, 3).year shouldBeEqualTo 2020
        yearMonthOf(2020, 3).monthValue shouldBeEqualTo 3
    }

    @Test
    fun `monthDayOf 생성`() {
        monthDayOf(3, 15).monthValue shouldBeEqualTo 3
        monthDayOf(3, 15).dayOfMonth shouldBeEqualTo 15

        monthDayOf(Month.MARCH, 15).month shouldBeEqualTo Month.MARCH
        monthDayOf(Month.MARCH, 15).dayOfMonth shouldBeEqualTo 15
    }

    @Test
    fun `Int와 Long을 Instant로 변환`() {
        val epochMillis = 1609459200000L // 2021-01-01T00:00:00Z

        // Int는 범위 제한이 있으므로 작은 값 사용
        val smallMillis = 123456789L
        smallMillis.toInt().toInstant().toEpochMilli() shouldBeEqualTo smallMillis
        epochMillis.toInstant().toEpochMilli() shouldBeEqualTo epochMillis
    }
}
