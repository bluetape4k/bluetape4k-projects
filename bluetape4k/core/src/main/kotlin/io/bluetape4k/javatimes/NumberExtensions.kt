package io.bluetape4k.javatimes

import io.bluetape4k.support.toIntExact
import java.time.Clock
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.Month
import java.time.MonthDay
import java.time.OffsetDateTime
import java.time.OffsetTime
import java.time.Period
import java.time.Year
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

/**
 * 현 시각을 [Instant]로 반환합니다.
 *
 * ```
 * val now = nowInstant()  // 현재 시각
 * ```
 *
 * @return zoneId 시간대 (기본값: [SystemZoneId])
 */
fun nowInstant(zoneId: ZoneId = SystemZoneId): Instant = Instant.now(Clock.system(zoneId))

/**
 * 현 시각을 UTC 기준의 [Instant]로 반환합니다.
 */
fun nowInstantUtc(): Instant = nowInstant(ZoneOffset.UTC)

/**
 * 현 시각을 [LocalTime]으로 반환합니다.
 *
 * ```
 * val now = nowLocalTime()  // 현재 시각
 * ```
 *
 * @return zoneId 시간대 (기본값: [SystemZoneId])
 */
fun nowLocalTime(zoneId: ZoneId = SystemZoneId): LocalTime = LocalTime.now(zoneId)

/**
 * 현 시각을 UTC 기준 clock으로 계산한 [LocalTime]으로 반환합니다.
 */
fun nowLocalTimeUtc(): LocalTime = nowLocalTime(ZoneOffset.UTC)

/**
 * 현 시각을 [LocalDate]로 반환합니다.
 *
 * ```
 * val now = nowLocalDate()  // 현재 시각
 * ```
 *
 * @return zoneId 시간대 (기본값: [SystemZoneId])
 */
fun nowLocalDate(zoneId: ZoneId = SystemZoneId): LocalDate = LocalDate.now(zoneId)

/**
 * 현 시각을 UTC 기준의 [LocalDate]로 반환합니다.
 */
fun nowLocalDateUtc(): LocalDate = nowLocalDate(ZoneOffset.UTC)

/**
 * 현 시각을 [LocalDateTime]로 반환합니다.
 *
 * ```
 * val now = nowLocalDateTime()  // 현재 시각
 * ```
 *
 * @return zoneId 시간대 (기본값: [SystemZoneId])
 */
fun nowLocalDateTime(zoneId: ZoneId = SystemZoneId): LocalDateTime = LocalDateTime.now(zoneId)

/**
 * 현 시각을 UTC 기준의 [LocalDateTime]으로 반환합니다.
 */
fun nowLocalDateTimeUtc(): LocalDateTime = nowLocalDateTime(ZoneOffset.UTC)

/**
 * 현 시각을 [OffsetDateTime]로 반환합니다.
 *
 * ```
 * val now = nowOffsetDateTime()  // 현재 시각
 * ```
 *
 * @return zoneId 시간대 (기본값: [SystemZoneId])
 */
fun nowOffsetDateTime(zoneId: ZoneId = SystemZoneId): OffsetDateTime = OffsetDateTime.now(zoneId)

/**
 * 현 시각을 UTC 기준의 [OffsetDateTime]으로 반환합니다.
 */
fun nowOffsetDateTimeUtc(): OffsetDateTime = nowOffsetDateTime(ZoneOffset.UTC)

/**
 * 현 시각을 [OffsetTime]으로 반환합니다.
 *
 * ```
 * val now = nowOffsetTime()  // 현재 시각
 * ```
 *
 * @return zoneId 시간대 (기본값: [SystemZoneId])
 */
fun nowOffsetTime(zoneId: ZoneId = SystemZoneId): OffsetTime = OffsetTime.now(zoneId)

/**
 * 현 시각을 UTC 기준의 [OffsetTime]으로 반환합니다.
 */
fun nowOffsetTimeUtc(): OffsetTime = nowOffsetTime(ZoneOffset.UTC)

/**
 * 현 시각을 [ZonedDateTime]로 반환합니다.
 *
 * ```
 * val now = nowZonedDateTime()  // 현재 시각
 * ```
 *
 * @return zoneId 시간대 (기본값: [SystemZoneId])
 */
fun nowZonedDateTime(zoneId: ZoneId = SystemZoneId): ZonedDateTime = ZonedDateTime.now(zoneId)

/**
 * 현 시각을 UTC 기준의 [ZonedDateTime]으로 반환합니다.
 */
fun nowZonedDateTimeUtc(): ZonedDateTime = nowZonedDateTime(ZoneOffset.UTC)

/**
 * [zonedId]에서 오늘이 시작하는 첫 유효 시각을 [Instant]로 반환합니다.
 * 시간대 전환으로 자정이 없으면 공백이 끝나는 시각을 사용합니다.
 *
 * ```kotlin
 * val start = todayInstant(ZoneId.of("Asia/Seoul"))
 * ```
 */
fun todayInstant(zonedId: ZoneId = SystemZoneId): Instant = Clock.system(zonedId).startOfToday()

@JvmSynthetic
internal fun Clock.startOfToday(): Instant = LocalDate.now(this).atStartOfDay(zone).toInstant()

/**
 * 오늘을 UTC 기준의 [Instant]로 반환합니다.
 */
fun todayInstantUtc(): Instant = todayInstant(ZoneOffset.UTC)

/**
 * 오늘을 [LocalDate]로 반환합니다.
 *
 * ```
 * val today = todayLocalDate()  // 오늘
 * ```
 *
 * @return zoneId 시간대 (기본값: [SystemZoneId])
 */
fun todayLocalDate(zoneId: ZoneId = SystemZoneId): LocalDate =
    nowLocalDate(zoneId)

/**
 * 오늘을 UTC 기준의 [LocalDate]로 반환합니다.
 */
fun todayLocalDateUtc(): LocalDate = todayLocalDate(ZoneOffset.UTC)


/**
 * 오늘을 [LocalDateTime]으로 반환합니다.
 *
 * ```
 * val today = todayLocalDateTime()  // 오늘
 * ```
 *
 * @return zoneId 시간대 (기본값: [SystemZoneId])
 */
fun todayLocalDateTime(zoneId: ZoneId = SystemZoneId): LocalDateTime =
    nowLocalDateTime(zoneId).truncatedTo(ChronoUnit.DAYS)

/**
 * 오늘을 UTC 기준의 [LocalDateTime]으로 반환합니다.
 */
fun todayLocalDateTimeUtc(): LocalDateTime = todayLocalDateTime(ZoneOffset.UTC)

/**
 * 오늘을 [OffsetDateTime]으로 반환합니다.
 *
 * ```
 * val today = todayOffsetDateTime()  // 오늘
 * ```
 *
 * @return zoneId 시간대 (기본값: [SystemZoneId])
 */
fun todayOffsetDateTime(zoneId: ZoneId = SystemZoneId): OffsetDateTime = nowOffsetDateTime(zoneId).truncatedTo(
    ChronoUnit.DAYS
)

/**
 * 오늘을 UTC 기준의 [OffsetDateTime]으로 반환합니다.
 */
fun todayOffsetDateTimeUtc(): OffsetDateTime = todayOffsetDateTime(ZoneOffset.UTC)

/**
 * 오늘을 [ZonedDateTime]으로 반환합니다.
 *
 * ```
 * val today = todayZonedDateTime()  // 오늘
 * ```
 *
 * @return zoneId 시간대 (기본값: [SystemZoneId])
 */
fun todayZonedDateTime(zoneId: ZoneId = SystemZoneId): ZonedDateTime =
    nowZonedDateTime(zoneId).truncatedTo(ChronoUnit.DAYS)

/**
 * 오늘을 UTC 기준의 [ZonedDateTime]으로 반환합니다.
 */
fun todayZonedDateTimeUtc(): ZonedDateTime = todayZonedDateTime(ZoneOffset.UTC)

/**
 * [Int] 값을 나노초 단위의 [Duration]으로 변환합니다.
 *
 * ```kotlin
 * val d = 100.nanos()  // Duration.ofNanos(100)
 * ```
 */
fun Int.nanos(): Duration = Duration.ofNanos(this.toLong())

/**
 * [Int] 값을 마이크로초 단위의 [Duration]으로 변환합니다.
 *
 * ```kotlin
 * val d = 50.micros()  // Duration.ofNanos(50_000)
 * ```
 */
fun Int.micros(): Duration = Duration.ofNanos(this.toLong() * 1000L)

/**
 * [Int] 값을 밀리초 단위의 [Duration]으로 변환합니다.
 *
 * ```kotlin
 * val d = 300.millis()  // Duration.ofMillis(300)
 * ```
 */
fun Int.millis(): Duration = Duration.ofMillis(this.toLong())

/**
 * [Int] 값을 초 단위의 [Duration]으로 변환합니다.
 *
 * ```kotlin
 * val d = 30.seconds()  // Duration.ofSeconds(30)
 * ```
 */
fun Int.seconds(): Duration = Duration.ofSeconds(this.toLong())

/**
 * [Int] 값을 분 단위의 [Duration]으로 변환합니다.
 *
 * ```kotlin
 * val d = 5.minutes()  // Duration.ofMinutes(5)
 * ```
 */
fun Int.minutes(): Duration = Duration.ofMinutes(this.toLong())

/**
 * [Int] 값을 시간 단위의 [Duration]으로 변환합니다.
 *
 * ```kotlin
 * val d = 2.hours()  // Duration.ofHours(2)
 * ```
 */
fun Int.hours(): Duration = Duration.ofHours(this.toLong())

/**
 * [Int] 값을 일 단위의 [Duration]으로 변환합니다.
 *
 * ```kotlin
 * val d = 7.days()  // Duration.ofDays(7)
 * ```
 */
fun Int.days(): Duration = Duration.ofDays(this.toLong())

/**
 * [Int] 값을 주 단위의 [Duration]으로 변환합니다.
 *
 * ```kotlin
 * val d = 2.weeks()  // Duration.ofDays(14)
 * ```
 */
fun Int.weeks(): Duration = toLong().weeks()

/**
 * [Int] 값을 일 단위의 [Period]로 변환합니다.
 *
 * ```kotlin
 * val p = 10.dayPeriod()  // Period.ofDays(10)
 * ```
 */
fun Int.dayPeriod(): Period = Period.ofDays(this)

/**
 * [Int] 값을 주 단위의 [Period]로 변환합니다.
 *
 * ```kotlin
 * val p = 3.weekPeriod()  // Period.ofWeeks(3)
 * ```
 */
fun Int.weekPeriod(): Period = Period.ofWeeks(this)

/**
 * [Int] 값을 월 단위의 [Period]로 변환합니다.
 *
 * ```kotlin
 * val p = 6.monthPeriod()  // Period.ofMonths(6)
 * ```
 */
fun Int.monthPeriod(): Period = Period.ofMonths(this)

/**
 * [Int] 값을 분기 단위의 [Period]로 변환합니다.
 *
 * ```kotlin
 * val p = 2.quarterPeriod()  // Period.ofMonths(6)
 * ```
 *
 * @throws IllegalArgumentException 월 환산 결과가 [Int] 범위를 벗어나는 경우
 */
fun Int.quarterPeriod(): Period = Period.ofMonths(toLong().toQuarterMonths())

/**
 * [Int] 값을 년 단위의 [Period]로 변환합니다.
 *
 * ```kotlin
 * val p = 1.yearPeriod()  // Period.ofYears(1)
 * ```
 */
fun Int.yearPeriod(): Period = Period.ofYears(this)

/**
 * 밀리초를 나노초로 변환합니다.
 *
 * ```kotlin
 * val nanos = 1.millisToNanos()  // 1_000_000
 * ```
 */
fun Int.millisToNanos(): Int = (this * 1e6).toInt()

/**
 * 해당 연도가 윤년인지 여부를 반환합니다.
 *
 * ```kotlin
 * 2024.isLeapYear()  // true
 * 2023.isLeapYear()  // false
 * ```
 */
fun Int.isLeapYear(): Boolean = Year.of(this).isLeap

/**
 * [Int]와 [Duration]을 곱합니다.
 *
 * ```kotlin
 * val d = 3 * Duration.ofSeconds(10)  // Duration.ofSeconds(30)
 * ```
 */
operator fun Int.times(duration: Duration): Duration = duration.multipliedBy(this.toLong())

/**
 * [Int]와 [Period]를 곱합니다.
 *
 * ```kotlin
 * val p = 3 * Period.ofMonths(2)  // Period.ofMonths(6)
 * ```
 */
operator fun Int.times(period: Period): Period = period.multipliedBy(this)

/**
 * [Duration]에 정수를 곱합니다.
 *
 * ```kotlin
 * val d = Duration.ofSeconds(5) * 3  // Duration.ofSeconds(15)
 * ```
 */
operator fun Duration.times(scalar: Int): Duration = multipliedBy(scalar.toLong())

/**
 * [Period]에 정수를 곱합니다.
 *
 * ```kotlin
 * val p = Period.ofDays(3) * 2  // Period.ofDays(6)
 * ```
 */
operator fun Period.times(scalar: Int): Period = multipliedBy(scalar)

/**
 * [Duration]을 정수로 나눕니다.
 *
 * ```kotlin
 * val d = Duration.ofSeconds(30) / 3  // Duration.ofSeconds(10)
 * ```
 */
operator fun Duration.div(scalar: Int): Duration = dividedBy(scalar.toLong())

/**
 * [Period]를 정수로 나눕니다.
 *
 * ```kotlin
 * val p = Period.of(2, 4, 6) / 2  // Period.of(1, 2, 3)
 * ```
 */
operator fun Period.div(scalar: Int): Period = Period.of(years / scalar, months / scalar, days / scalar)

/**
 * [Int] 값을 epoch 밀리초로 간주하여 [Instant]를 생성합니다.
 *
 * ```kotlin
 * val instant = 1_000.toInstant()  // Instant.ofEpochMilli(1_000)
 * ```
 */
fun Int.toInstant(): Instant = Instant.ofEpochMilli(this.toLong())


/**
 * [Long] 값을 나노초 단위의 [Duration]으로 변환합니다.
 *
 * ```kotlin
 * val d = 100L.nanos()  // Duration.ofNanos(100)
 * ```
 */
fun Long.nanos(): Duration = Duration.ofNanos(this)

/**
 * [Long] 값을 마이크로초 단위의 [Duration]으로 변환합니다.
 *
 * ```kotlin
 * val d = 50L.micros()  // Duration.ofNanos(50_000)
 * ```
 */
fun Long.micros(): Duration = Duration.ofNanos(this * 1000L)

/**
 * [Long] 값을 밀리초 단위의 [Duration]으로 변환합니다.
 *
 * ```kotlin
 * val d = 300L.millis()  // Duration.ofMillis(300)
 * ```
 */
fun Long.millis(): Duration = Duration.ofMillis(this)

/**
 * [Long] 값을 초 단위의 [Duration]으로 변환합니다.
 *
 * ```kotlin
 * val d = 30L.seconds()  // Duration.ofSeconds(30)
 * ```
 */
fun Long.seconds(): Duration = Duration.ofSeconds(this)

/**
 * [Long] 값을 분 단위의 [Duration]으로 변환합니다.
 *
 * ```kotlin
 * val d = 5L.minutes()  // Duration.ofMinutes(5)
 * ```
 */
fun Long.minutes(): Duration = Duration.ofMinutes(this)

/**
 * [Long] 값을 시간 단위의 [Duration]으로 변환합니다.
 *
 * ```kotlin
 * val d = 2L.hours()  // Duration.ofHours(2)
 * ```
 */
fun Long.hours(): Duration = Duration.ofHours(this)

/**
 * [Long] 값을 일 단위의 [Duration]으로 변환합니다.
 *
 * ```kotlin
 * val d = 7L.days()  // Duration.ofDays(7)
 * ```
 */
fun Long.days(): Duration = Duration.ofDays(this)

/**
 * [Long] 값을 주 단위의 [Duration]으로 변환합니다.
 *
 * ```kotlin
 * val d = 2L.weeks()  // Duration.ofDays(14)
 * ```
 *
 * @throws ArithmeticException 주 수를 일수 또는 초로 변환할 때 Long 범위를 벗어나는 경우
 */
fun Long.weeks(): Duration = Math.multiplyExact(this, DaysPerWeek.toLong()).days()

/**
 * [Long] 값을 일 단위의 [Period]로 변환합니다.
 *
 * `java.time.Period`가 [Int] 구성 요소를 사용하므로 [Long] 값은 [Int] 범위 안에서만 변환됩니다.
 *
 * ```kotlin
 * val p = 10L.dayPeriod()  // Period.ofDays(10)
 * ```
 */
fun Long.dayPeriod(): Period = Period.ofDays(toIntExact())

/**
 * [Long] 값을 주 단위의 [Period]로 변환합니다.
 *
 * `java.time.Period`가 [Int] 구성 요소를 사용하므로 [Long] 값은 [Int] 범위 안에서만 변환됩니다.
 *
 * ```kotlin
 * val p = 3L.weekPeriod()  // Period.ofWeeks(3)
 * ```
 */
fun Long.weekPeriod(): Period = Period.ofWeeks(toIntExact())

/**
 * [Long] 값을 월 단위의 [Period]로 변환합니다.
 *
 * `java.time.Period`가 [Int] 구성 요소를 사용하므로 [Long] 값은 [Int] 범위 안에서만 변환됩니다.
 *
 * ```kotlin
 * val p = 6L.monthPeriod()  // Period.ofMonths(6)
 * ```
 */
fun Long.monthPeriod(): Period = Period.ofMonths(toIntExact())

/**
 * [Long] 값을 분기 단위의 [Period]로 변환합니다.
 *
 * `java.time.Period`가 [Int] 구성 요소를 사용하므로 월로 환산한 결과가 [Int] 범위 안일 때만 변환됩니다.
 *
 * ```kotlin
 * val p = 2L.quarterPeriod()  // Period.ofMonths(6)
 * ```
 *
 * @throws IllegalArgumentException 월 환산 결과가 [Int] 범위를 벗어나는 경우
 */
fun Long.quarterPeriod(): Period = Period.ofMonths(toQuarterMonths())

private fun Long.toQuarterMonths(): Int = try {
    Math.multiplyExact(this, MonthsPerQuarter.toLong()).toIntExact()
} catch (e: ArithmeticException) {
    throw IllegalArgumentException("Quarter value is out of Period month range. value=$this", e)
}

/**
 * [Long] 값을 년 단위의 [Period]로 변환합니다.
 *
 * `java.time.Period`가 [Int] 구성 요소를 사용하므로 [Long] 값은 [Int] 범위 안에서만 변환됩니다.
 *
 * ```kotlin
 * val p = 1L.yearPeriod()  // Period.ofYears(1)
 * ```
 */
fun Long.yearPeriod(): Period = Period.ofYears(toIntExact())

/**
 * 밀리초를 나노초로 변환합니다.
 *
 * ```kotlin
 * val nanos = 1L.millisToNanos()  // 1_000_000L
 * ```
 */
fun Long.millisToNanos(): Long = this * NanosPerMillis

/**
 * 해당 연도가 윤년인지 여부를 반환합니다.
 *
 * ```kotlin
 * 2024L.isLeapYear()  // true
 * 2023L.isLeapYear()  // false
 * ```
 */
fun Long.isLeapYear(): Boolean = Year.of(this.toInt()).isLeap

/**
 * [Long]과 [Duration]을 곱합니다.
 *
 * ```kotlin
 * val d = 3L * Duration.ofSeconds(10)  // Duration.ofSeconds(30)
 * ```
 */
operator fun Long.times(duration: Duration): Duration = duration.multipliedBy(this)

/**
 * [Long]과 [Period]를 곱합니다.
 *
 * 곱셈 인자는 [Int] 범위 안에서만 허용됩니다.
 *
 * ```kotlin
 * val p = 3L * Period.ofMonths(2)  // Period.ofMonths(6)
 * ```
 */
operator fun Long.times(period: Period): Period = period.multipliedBy(toIntExact())

/**
 * [Duration]에 정수를 곱합니다.
 *
 * ```kotlin
 * val d = Duration.ofSeconds(5) * 3L  // Duration.ofSeconds(15)
 * ```
 */
operator fun Duration.times(scalar: Long): Duration = multipliedBy(scalar)

/**
 * [Period]에 정수를 곱합니다.
 *
 * 곱셈 인자는 [Int] 범위 안에서만 허용됩니다.
 *
 * ```kotlin
 * val p = Period.ofDays(3) * 2L  // Period.ofDays(6)
 * ```
 */
operator fun Period.times(scalar: Long): Period = multipliedBy(scalar.toIntExact())

/**
 * [Duration]을 정수로 나눕니다.
 *
 * ```kotlin
 * val d = Duration.ofSeconds(30) / 3L  // Duration.ofSeconds(10)
 * ```
 */
operator fun Duration.div(scalar: Long): Duration = dividedBy(scalar)

/**
 * [Period]를 정수로 나눕니다.
 *
 * divisor는 0이 아니어야 하며 [Int] 범위 안에서만 허용됩니다.
 *
 * ```kotlin
 * val p = Period.of(2, 4, 6) / 2L  // Period.of(1, 2, 3)
 * ```
 */
operator fun Period.div(scalar: Long): Period {
    require(scalar != 0L) { "scalar must not be zero" }
    val intScalar = scalar.toIntExact()
    return Period.of(years / intScalar, months / intScalar, days / intScalar)
}

/**
 * [Long] 값을 epoch 밀리초로 간주하여 [Instant]를 생성합니다.
 *
 * ```kotlin
 * val instant = 1_614_556_800_000L.toInstant()  // 2021-03-01T00:00:00Z
 * ```
 */
fun Long.toInstant(): Instant = Instant.ofEpochMilli(this)

/**
 * 연도와 월로 [YearMonth]를 생성합니다.
 *
 * ```kotlin
 * val ym = yearMonthOf(2024, Month.MARCH)  // 2024-03
 * ```
 */
fun yearMonthOf(year: Int, month: Month): YearMonth = YearMonth.of(year, month)

/**
 * 연도와 월 번호로 [YearMonth]를 생성합니다.
 *
 * ```kotlin
 * val ym = yearMonthOf(2024, 3)  // 2024-03
 * ```
 */
fun yearMonthOf(year: Int, monthOfYear: Int): YearMonth = YearMonth.of(year, monthOfYear)

/**
 * 월과 일로 [MonthDay]를 생성합니다.
 *
 * ```kotlin
 * val md = monthDayOf(3, 15)  // --03-15
 * ```
 */
fun monthDayOf(monthOfYear: Int, dayOfMonth: Int): MonthDay = MonthDay.of(monthOfYear, dayOfMonth)

/**
 * 월과 일로 [MonthDay]를 생성합니다.
 *
 * ```kotlin
 * val md = monthDayOf(Month.MARCH, 15)  // --03-15
 * ```
 */
fun monthDayOf(month: Month, dayOfMonth: Int): MonthDay = MonthDay.of(month, dayOfMonth)

/**
 * 현재 시각의 [LocalDate]
 */
val NowLocalDate: LocalDate get() = LocalDate.now()

/**
 * 현재 시각의 [LocalTime]
 */
val NowLocalTime: LocalTime get() = LocalTime.now()

/**
 * 현재 시각의 [LocalDateTime]
 */
val NowLocalDateTime: LocalDateTime get() = LocalDateTime.now()

/**
 * [Duration]의 초 부분을 구조 분해 선언으로 가져옵니다.
 *
 * ```kotlin
 * val (secs, nanos) = Duration.ofSeconds(5, 100)
 * // secs == 5L, nanos == 100
 * ```
 */
operator fun Duration.component1(): Long = this.seconds

/**
 * [Duration]의 나노초 부분을 구조 분해 선언으로 가져옵니다.
 *
 * ```kotlin
 * val (secs, nanos) = Duration.ofSeconds(5, 100)
 * // nanos == 100
 * ```
 */
operator fun Duration.component2(): Int = this.nano

/**
 * [Period]의 년 부분을 구조 분해 선언으로 가져옵니다.
 *
 * ```kotlin
 * val (years, months, days) = Period.of(1, 2, 3)
 * // years == 1
 * ```
 */
operator fun Period.component1(): Int = this.years

/**
 * [Period]의 월 부분을 구조 분해 선언으로 가져옵니다.
 *
 * ```kotlin
 * val (years, months, days) = Period.of(1, 2, 3)
 * // months == 2
 * ```
 */
operator fun Period.component2(): Int = this.months

/**
 * [Period]의 일 부분을 구조 분해 선언으로 가져옵니다.
 *
 * ```kotlin
 * val (years, months, days) = Period.of(1, 2, 3)
 * // days == 3
 * ```
 */
operator fun Period.component3(): Int = this.days

/**
 * [Year]에 [Month]를 더하여 [YearMonth]를 생성합니다.
 *
 * ```kotlin
 * val ym = Year.of(2024) + Month.MARCH  // 2024-03
 * ```
 */
operator fun Year.plus(month: Month): YearMonth = atMonth(month)

/**
 * [Year]에 [MonthDay]를 더하여 [LocalDate]를 생성합니다.
 *
 * ```kotlin
 * val date = Year.of(2024) + MonthDay.of(3, 15)  // 2024-03-15
 * ```
 */
operator fun Year.plus(monthDay: MonthDay): LocalDate = atMonthDay(monthDay)

/**
 * [Year]에 년수를 더합니다.
 *
 * ```kotlin
 * val y = Year.of(2024) + 1  // 2025
 * ```
 */
operator fun Year.plus(years: Int): Year = plusYears(years.toLong())

/**
 * [Year]에서 년수를 뺍니다.
 *
 * ```kotlin
 * val y = Year.of(2024) - 1  // 2023
 * ```
 */
operator fun Year.minus(years: Int): Year = minusYears(years.toLong())

/**
 * [Month]에 월수를 더합니다.
 *
 * ```kotlin
 * val m = Month.JANUARY + 2  // MARCH
 * ```
 */
operator fun Month.plus(months: Int): Month = plus(months.toLong())

/**
 * [Month]에서 월수를 뺍니다.
 *
 * ```kotlin
 * val m = Month.MARCH - 2  // JANUARY
 * ```
 */
operator fun Month.minus(months: Int): Month = minus(months.toLong())

/**
 * [YearMonth]에 [Year]를 더합니다.
 *
 * ```kotlin
 * val ym = YearMonth.of(2023, 3) + Year.of(1)  // 2024-03
 * ```
 */
operator fun YearMonth.plus(year: Year): YearMonth = plusYears(year.value.toLong())

/**
 * [YearMonth]에 [Month]를 더합니다.
 *
 * ```kotlin
 * val ym = YearMonth.of(2024, 1) + Month.FEBRUARY  // 2024-03
 * ```
 */
operator fun YearMonth.plus(month: Month): YearMonth = plusMonths(month.value.toLong())

/**
 * [Year]를 1년 증가시킵니다.
 *
 * ```kotlin
 * var y = Year.of(2024)
 * y++  // 2025
 * ```
 */
operator fun Year.inc(): Year = plusYears(1L)

/**
 * [Year]를 1년 감소시킵니다.
 *
 * ```kotlin
 * var y = Year.of(2024)
 * y--  // 2023
 * ```
 */
operator fun Year.dec(): Year = minusYears(1L)

/**
 * [Month]를 1개월 증가시킵니다.
 *
 * ```kotlin
 * var m = Month.JANUARY
 * m++  // FEBRUARY
 * ```
 */
operator fun Month.inc(): Month = plus(1L)

/**
 * [Month]를 1개월 감소시킵니다.
 *
 * ```kotlin
 * var m = Month.MARCH
 * m--  // FEBRUARY
 * ```
 */
operator fun Month.dec(): Month = minus(1L)

/**
 * [DayOfWeek]를 하루 증가시킵니다.
 *
 * ```kotlin
 * var dow = DayOfWeek.MONDAY
 * dow++  // TUESDAY
 * ```
 */
operator fun DayOfWeek.inc(): DayOfWeek = plus(1L)

/**
 * [DayOfWeek]를 하루 감소시킵니다.
 *
 * ```kotlin
 * var dow = DayOfWeek.WEDNESDAY
 * dow--  // TUESDAY
 * ```
 */
operator fun DayOfWeek.dec(): DayOfWeek = minus(1L)
