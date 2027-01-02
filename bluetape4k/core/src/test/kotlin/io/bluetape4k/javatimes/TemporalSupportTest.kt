package io.bluetape4k.javatimes

import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeFalse
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.logging.KLogging
import org.junit.jupiter.api.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.OffsetTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.chrono.JapaneseDate
import java.time.temporal.ChronoUnit
import java.time.temporal.Temporal

class TemporalSupportTest {

    companion object: KLogging()

    @Test
    fun `주 시작 계산은 일본력 날짜의 기존 월요일 변환을 유지한다`() {
        val date = JapaneseDate.from(LocalDate.of(2025, 1, 1))
        date.startOf(ChronoUnit.WEEKS) shouldBeEqualTo JapaneseDate.from(LocalDate.of(2024, 12, 30))
    }

    @Test
    fun `일요일의 자정 공백은 월요일 시작 시각에 영향을 주지 않는다`() {
        val zone = ZoneId.of("America/Sao_Paulo")
        val sunday = LocalDate.of(2018, 11, 4).atTime(LocalTime.NOON).atZone(zone)
        val monday = LocalDate.of(2018, 10, 29).atStartOfDay(zone)

        sunday.startOf(ChronoUnit.WEEKS) shouldBeEqualTo monday
        sunday.startOfWeek() shouldBeEqualTo monday
    }

    @Test
    fun `주 시작은 연도를 넘어도 월요일이며 지역 시각의 나노초까지 제거한다`() {
        val input = LocalDateTime.of(2025, 1, 1, 10, 15, 30, 123)
        val monday = LocalDate.of(2024, 12, 30)
        val offset = ZoneOffset.ofHours(9)
        val zone = ZoneId.of("Europe/Paris")

        input.toLocalDate().startOf(ChronoUnit.WEEKS) shouldBeEqualTo monday
        input.startOf(ChronoUnit.WEEKS) shouldBeEqualTo monday.atStartOfDay()
        input.atOffset(offset).startOf(ChronoUnit.WEEKS) shouldBeEqualTo monday.atStartOfDay().atOffset(offset)
        input.atZone(zone).startOf(ChronoUnit.WEEKS) shouldBeEqualTo monday.atStartOfDay(zone)
        monday.atTime(LocalTime.NOON).startOf(ChronoUnit.WEEKS) shouldBeEqualTo monday.atStartOfDay()
    }

    @Test
    fun `Instant의 주 시작은 UTC 월요일 자정이다`() {
        val sunday = Instant.parse("2025-01-05T23:59:59.999999999Z")
        val monday = Instant.parse("2025-01-06T00:00:00Z")

        sunday.startOf(ChronoUnit.WEEKS) shouldBeEqualTo Instant.parse("2024-12-30T00:00:00Z")
        monday.startOf(ChronoUnit.WEEKS) shouldBeEqualTo monday
    }

    @Test
    fun `비 ISO 지역 일시는 전달한 시간대를 적용한다`() {
        val date = LocalDate.of(2024, 1, 1)
        val local = JapaneseDate.from(date).atTime(LocalTime.NOON)
        listOf(ZoneOffset.UTC, ZoneId.of("Asia/Seoul"), ZoneOffset.ofHours(-7)).forEach { zone ->
            val expected = date.atTime(LocalTime.NOON).atZone(zone).toInstant().toEpochMilli()
            local.toEpochMillis(zone) shouldBeEqualTo expected
            date.atTime(LocalTime.NOON).toEpochMillis(zone) shouldBeEqualTo expected
        }
    }

    @Test
    fun `비 ISO 시간대 일시는 전달한 시간대와 무관하게 중복 시각의 오프셋을 보존한다`() {
        val local = JapaneseDate.from(LocalDate.of(2026, 11, 1)).atTime(LocalTime.of(1, 30))
        val first = local.atZone(ZoneId.of("America/New_York"))
        listOf(first, first.withLaterOffsetAtOverlap()).forEach { zoned ->
            val expected = zoned.toInstant().toEpochMilli()
            zoned.toEpochMillis() shouldBeEqualTo expected
            zoned.toEpochMillis(ZoneId.of("Asia/Seoul")) shouldBeEqualTo expected
        }
    }

    @Test
    fun `Instant의 UTC 날짜는 epoch 이전에도 내림으로 계산한다`() {
        val previousDay = Instant.parse("1969-12-31T00:00:00Z")
        previousDay.minusNanos(1).toEpochDay() shouldBeEqualTo -2L
        previousDay.toEpochDay() shouldBeEqualTo -1L
        previousDay.plusNanos(1).toEpochDay() shouldBeEqualTo -1L
        Instant.ofEpochMilli(-1).toEpochDay() shouldBeEqualTo -1L
        Instant.EPOCH.minusNanos(1).toEpochDay() shouldBeEqualTo -1L
        Instant.EPOCH.toEpochDay() shouldBeEqualTo 0L
        Instant.EPOCH.plusNanos(1).toEpochDay() shouldBeEqualTo 0L
    }

    @Test
    fun `Instant 양 끝의 날짜도 밀리초 변환 없이 계산한다`() {
        // Instant는 LocalDate보다 양쪽으로 1년씩 넓으며 양 끝의 연도는 모두 윤년이다.
        Instant.MIN.toEpochDay() shouldBeEqualTo LocalDate.MIN.toEpochDay() - 366L
        Instant.MAX.toEpochDay() shouldBeEqualTo LocalDate.MAX.toEpochDay() + 366L
    }

    @Test
    fun `get startOfYear from Temporal`() {
        nowInstant().startOfYear().toZonedDateTime().dayOfYear shouldBeEqualTo 1
        nowLocalDate().startOfYear().dayOfYear shouldBeEqualTo 1
        nowLocalDateTime().startOfYear().dayOfYear shouldBeEqualTo 1
        nowOffsetDateTime().startOfYear().dayOfYear shouldBeEqualTo 1
        nowZonedDateTime().startOfYear().dayOfYear shouldBeEqualTo 1
    }

    @Test
    fun `get startOfMonth from Temporal`() {
        nowInstant().startOfMonth().toZonedDateTime().dayOfMonth shouldBeEqualTo 1
        nowLocalDate().startOfMonth().dayOfMonth shouldBeEqualTo 1
        nowLocalDateTime().startOfMonth().dayOfMonth shouldBeEqualTo 1
        nowOffsetDateTime().startOfMonth().dayOfMonth shouldBeEqualTo 1
        nowZonedDateTime().startOfMonth().dayOfMonth shouldBeEqualTo 1
    }

    @Test
    fun `get startOfDay from Temporal`() {

        // NOTE : Time zone에 따른 시간을 고려해야 합니다
        nowInstant().startOfDay().toZonedDateTime(ZoneOffset.UTC).hour shouldBeEqualTo 0

        nowLocalDateTime().startOfDay().hour shouldBeEqualTo 0
        nowOffsetDateTime().startOfDay().hour shouldBeEqualTo 0
        nowZonedDateTime().startOfDay().hour shouldBeEqualTo 0
    }

    @Test
    fun `get startOfHour from Temporal`() {

        nowInstant().startOfHour().toZonedDateTime(ZoneOffset.UTC).minute shouldBeEqualTo 0

        nowLocalDateTime().startOfHour().minute shouldBeEqualTo 0
        nowOffsetDateTime().startOfHour().minute shouldBeEqualTo 0
        nowZonedDateTime().startOfHour().minute shouldBeEqualTo 0

        nowLocalTime().startOfHour().minute shouldBeEqualTo 0
        nowOffsetTime().startOfHour().minute shouldBeEqualTo 0
    }

    @Test
    fun `get startOfMinute from Temporal`() {

        nowInstant().startOfMinute().toZonedDateTime(ZoneOffset.UTC).second shouldBeEqualTo 0

        nowLocalDateTime().startOfMinute().second shouldBeEqualTo 0
        nowOffsetDateTime().startOfMinute().second shouldBeEqualTo 0
        nowZonedDateTime().startOfMinute().second shouldBeEqualTo 0

        nowLocalTime().startOfMinute().second shouldBeEqualTo 0
        nowOffsetTime().startOfMinute().second shouldBeEqualTo 0
    }

    @Test
    fun `get startOfSecond from Temporal`() {

        nowInstant().startOfSecond().toZonedDateTime(ZoneOffset.UTC).nano shouldBeEqualTo 0

        nowLocalDateTime().startOfSecond().nano shouldBeEqualTo 0
        nowOffsetDateTime().startOfSecond().nano shouldBeEqualTo 0
        nowZonedDateTime().startOfSecond().nano shouldBeEqualTo 0

        nowLocalTime().startOfSecond().nano shouldBeEqualTo 0
        nowOffsetTime().startOfSecond().nano shouldBeEqualTo 0
    }

    @Test
    fun `temporal adjuster operators`() {
        val now = localDateTimeOf(2020, 10, 14, 6, 55, 44)

        now.firstOfMonth shouldBeEqualTo localDateTimeOf(2020, 10, 1, 6, 55, 44)
        now.lastOfMonth shouldBeEqualTo localDateTimeOf(2020, 10, 31, 6, 55, 44)
        now.firstOfNextMonth shouldBeEqualTo localDateTimeOf(2020, 11, 1, 6, 55, 44)

        now.firstOfYear shouldBeEqualTo localDateTimeOf(2020, 1, 1, 6, 55, 44)
        now.lastOfYear shouldBeEqualTo localDateTimeOf(2020, 12, 31, 6, 55, 44)
        now.firstOfNextYear shouldBeEqualTo localDateTimeOf(2021, 1, 1, 6, 55, 44)
    }

    @Test
    fun `temporal adjuster by with operator`() {
        val now = localDateTimeOf(2020, 10, 14, 6, 55, 44)

        now.dayOfWeekInMonth(1, DayOfWeek.MONDAY) shouldBeEqualTo localDateTimeOf(2020, 10, 5, 6, 55, 44)
        now.dayOfWeekInMonth(2, DayOfWeek.MONDAY) shouldBeEqualTo localDateTimeOf(2020, 10, 12, 6, 55, 44)
        now.dayOfWeekInMonth(5, DayOfWeek.MONDAY) shouldBeEqualTo localDateTimeOf(2020, 11, 2, 6, 55, 44)

        now.firstInMonth(DayOfWeek.MONDAY) shouldBeEqualTo localDateTimeOf(2020, 10, 5, 6, 55, 44)
        now.firstInMonth(DayOfWeek.TUESDAY) shouldBeEqualTo localDateTimeOf(2020, 10, 6, 6, 55, 44)
        now.firstInMonth(DayOfWeek.SUNDAY) shouldBeEqualTo localDateTimeOf(2020, 10, 4, 6, 55, 44)

        now.lastInMonth(DayOfWeek.MONDAY) shouldBeEqualTo localDateTimeOf(2020, 10, 26, 6, 55, 44)
        now.lastInMonth(DayOfWeek.FRIDAY) shouldBeEqualTo localDateTimeOf(2020, 10, 30, 6, 55, 44)
        now.lastInMonth(DayOfWeek.SUNDAY) shouldBeEqualTo localDateTimeOf(2020, 10, 25, 6, 55, 44)

        now.previous(DayOfWeek.MONDAY) shouldBeEqualTo localDateTimeOf(2020, 10, 12, 6, 55, 44)
        now.previousOrSame(DayOfWeek.MONDAY) shouldBeEqualTo localDateTimeOf(2020, 10, 12, 6, 55, 44)
        now.previousOrSame(DayOfWeek.WEDNESDAY) shouldBeEqualTo localDateTimeOf(2020, 10, 14, 6, 55, 44)

        now.next(DayOfWeek.MONDAY) shouldBeEqualTo localDateTimeOf(2020, 10, 19, 6, 55, 44)
        now.nextOrSame(DayOfWeek.MONDAY) shouldBeEqualTo localDateTimeOf(2020, 10, 19, 6, 55, 44)
        now.nextOrSame(DayOfWeek.WEDNESDAY) shouldBeEqualTo localDateTimeOf(2020, 10, 14, 6, 55, 44)
    }

    @Test
    fun `Temporal supports operator`() {
        (nowInstant() supports ChronoUnit.ERAS).shouldBeFalse()
        (nowInstant() supports ChronoUnit.CENTURIES).shouldBeFalse()
        (nowInstant() supports ChronoUnit.YEARS).shouldBeFalse()
        (nowInstant() supports ChronoUnit.MONTHS).shouldBeFalse()

        (nowInstant() supports ChronoUnit.DAYS).shouldBeTrue()
        (nowInstant() supports ChronoUnit.HALF_DAYS).shouldBeTrue()
        (nowInstant() supports ChronoUnit.HOURS).shouldBeTrue()

        (nowZonedDateTime() supports ChronoUnit.ERAS).shouldBeTrue()
        (nowZonedDateTime() supports ChronoUnit.CENTURIES).shouldBeTrue()
        (nowZonedDateTime() supports ChronoUnit.YEARS).shouldBeTrue()
        (nowZonedDateTime() supports ChronoUnit.DAYS).shouldBeTrue()
        (nowZonedDateTime() supports ChronoUnit.HALF_DAYS).shouldBeTrue()
        (nowZonedDateTime() supports ChronoUnit.HOURS).shouldBeTrue()

        (nowLocalDate() supports ChronoUnit.ERAS).shouldBeTrue()
        (nowLocalDate() supports ChronoUnit.CENTURIES).shouldBeTrue()
        (nowLocalDate() supports ChronoUnit.YEARS).shouldBeTrue()
        (nowLocalDate() supports ChronoUnit.DAYS).shouldBeTrue()
        (nowLocalDate() supports ChronoUnit.HALF_DAYS).shouldBeFalse()
        (nowLocalDate() supports ChronoUnit.HOURS).shouldBeFalse()

        (nowLocalDateTime() supports ChronoUnit.ERAS).shouldBeTrue()
        (nowLocalDateTime() supports ChronoUnit.CENTURIES).shouldBeTrue()
        (nowLocalDateTime() supports ChronoUnit.YEARS).shouldBeTrue()
        (nowLocalDateTime() supports ChronoUnit.DAYS).shouldBeTrue()
        (nowLocalDateTime() supports ChronoUnit.HALF_DAYS).shouldBeTrue()
        (nowLocalDateTime() supports ChronoUnit.HOURS).shouldBeTrue()
    }

    @Test
    fun `startOfWeek for Instant 는 UTC 월요일 00시 Instant를 반환한다`() {
        val instant = Instant.parse("2025-11-05T10:15:30Z") // Wednesday
        val start = instant.startOfWeek()

        start.toZonedDateTime(ZoneOffset.UTC).dayOfWeek shouldBeEqualTo DayOfWeek.MONDAY
        start.toZonedDateTime(ZoneOffset.UTC).hour shouldBeEqualTo 0
        start.toZonedDateTime(ZoneOffset.UTC).minute shouldBeEqualTo 0
        start.toZonedDateTime(ZoneOffset.UTC).second shouldBeEqualTo 0
    }

    @Test
    fun `startOfYear와 startOfMonth 는 기존 zone offset을 보존한다`() {
        val offset = ZoneOffset.ofHours(9)
        val offsetDateTime = offsetDateTimeOf(2025, 8, 17, 11, 22, 33, 0, offset)
        val startOfYear = offsetDateTime.startOfYear()
        val startOfMonth = offsetDateTime.startOfMonth()

        startOfYear.offset shouldBeEqualTo offset
        startOfYear.monthValue shouldBeEqualTo 1
        startOfYear.dayOfMonth shouldBeEqualTo 1
        startOfYear.hour shouldBeEqualTo 0

        startOfMonth.offset shouldBeEqualTo offset
        startOfMonth.monthValue shouldBeEqualTo 8
        startOfMonth.dayOfMonth shouldBeEqualTo 1
        startOfMonth.hour shouldBeEqualTo 0

        val zone = ZoneId.of("Asia/Seoul")
        val zonedDateTime = zonedDateTimeOf(2025, 8, 17, 11, 22, 33, 0, zone)
        zonedDateTime.startOfYear().zone shouldBeEqualTo zone
        zonedDateTime.startOfMonth().zone shouldBeEqualTo zone
    }

    @Test
    fun `LocalDate toEpochMillis 는 zoneId 인자에 따라 계산된다`() {
        val date = LocalDate.of(1970, 1, 1)

        date.toEpochMillis(ZoneOffset.UTC) shouldBeEqualTo 0L
        date.toEpochMillis(ZoneOffset.ofHours(9)) shouldBeEqualTo -9L * 60L * 60L * 1000L
    }

    @Test
    fun `temporal conversion preserves the instant in the requested zone`() {
        val zone = ZoneId.of("Asia/Seoul")
        val instant = Instant.parse("2025-08-17T03:22:33Z")
        val localDate = LocalDate.of(2025, 8, 17)
        val localDateTime = LocalDateTime.of(2025, 8, 17, 12, 22, 33)
        val offsetDateTime = OffsetDateTime.of(localDateTime, ZoneOffset.ofHours(9))
        val zonedDateTime = ZonedDateTime.of(localDateTime, zone)

        instant.asTemporal() shouldBeEqualTo instant
        localDate.asTemporal(ZoneOffset.UTC) shouldBeEqualTo localDate
        localDateTime.asTemporal(ZoneOffset.ofHours(9)) shouldBeEqualTo localDateTime
        offsetDateTime.asTemporal(ZoneOffset.UTC) shouldBeEqualTo
                offsetDateTime.toInstant().atOffset(ZoneOffset.UTC)
        zonedDateTime.asTemporal(ZoneOffset.UTC) shouldBeEqualTo
                zonedDateTime.toInstant().atZone(ZoneOffset.UTC)

        val expectedEpochDay = localDate.toEpochDay()
        listOf<Temporal>(instant, localDate, localDateTime, offsetDateTime, zonedDateTime)
            .forEach { temporal -> temporal.toEpochDay() shouldBeEqualTo expectedEpochDay }
    }

    @Test
    fun `startOfMillis truncates supported temporal values`() {
        (Instant.parse("2025-08-17T03:22:33.123456789Z") as Temporal).startOfMillis() shouldBeEqualTo
                Instant.parse("2025-08-17T03:22:33.123Z")
        (LocalDateTime.parse("2025-08-17T12:22:33.123456789") as Temporal).startOfMillis() shouldBeEqualTo
                LocalDateTime.parse("2025-08-17T12:22:33.123")
        (OffsetDateTime.parse("2025-08-17T12:22:33.123456789+09:00") as Temporal).startOfMillis() shouldBeEqualTo
                OffsetDateTime.parse("2025-08-17T12:22:33.123+09:00")
        (ZonedDateTime.parse("2025-08-17T12:22:33.123456789+09:00[Asia/Seoul]") as Temporal)
            .startOfMillis() shouldBeEqualTo
                ZonedDateTime.parse("2025-08-17T12:22:33.123+09:00[Asia/Seoul]")
        (LocalTime.parse("12:22:33.123456789") as Temporal).startOfMillis() shouldBeEqualTo
                LocalTime.parse("12:22:33.123")
        (OffsetTime.parse("12:22:33.123456789+09:00") as Temporal).startOfMillis() shouldBeEqualTo
                OffsetTime.parse("12:22:33.123+09:00")
    }
}
