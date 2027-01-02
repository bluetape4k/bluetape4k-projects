package io.bluetape4k.javatimes

import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.OffsetTime
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * [OffsetDateTime]을 생성합니다.
 *
 * [offset]을 생략하면 대상 일시의 [SystemZoneId] 규칙을 적용합니다.
 * 중복 시각에는 전환 전 오프셋을 사용하고 존재하지 않는 시각에는 [DateTimeException]을 던집니다.
 * [offset]을 명시하면 시스템 시간대와 무관하게 해당 값을 사용합니다.
 *
 * ```kotlin
 * val offsetDateTime = offsetDateTimeOf(2021, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC)
 * ```
 */
fun offsetDateTimeOf(
    year: Int,
    monthOfYear: Int = 1,
    dayOfMonth: Int = 1,
    hourOfDay: Int = 0,
    minuteOfHour: Int = 0,
    secondOfMinute: Int = 0,
    milliOfSecond: Int = 0,
    offset: ZoneOffset = localDateTimeOf(
        year, monthOfYear, dayOfMonth, hourOfDay, minuteOfHour, secondOfMinute, milliOfSecond
    ).validOffsetIn(SystemZoneId),
): OffsetDateTime =
    OffsetDateTime.of(
        year,
        monthOfYear,
        dayOfMonth,
        hourOfDay,
        minuteOfHour,
        secondOfMinute,
        milliOfSecond.millisToNanos(),
        offset
    )

/**
 * [OffsetDateTime]을 생성합니다.
 *
 * [offset]을 생략하면 대상 일시의 [SystemZoneId] 규칙을 적용합니다.
 * 중복 시각에는 전환 전 오프셋을 사용하고 존재하지 않는 시각에는 [DateTimeException]을 던집니다.
 * [offset]을 명시하면 시스템 시간대와 무관하게 해당 값을 사용합니다.
 *
 * ```kotlin
 * val localDate = LocalDate.of(2021, 1, 1)
 * val localTime = LocalTime.of(0, 0, 0, 0)
 * val offset = ZoneOffset.UTC
 * val offsetDateTime = offsetDateTimeOf(localDate, localTime, offset)
 * ```
 *
 * @param localDate 날짜 정보
 * @param localTime 시간 정보
 * @param offset 시간대 정보
 */
fun offsetDateTimeOf(
    localDate: LocalDate = LocalDate.ofEpochDay(0),
    localTime: LocalTime = LocalTime.ofSecondOfDay(0),
    offset: ZoneOffset = localDate.atTime(localTime).validOffsetIn(SystemZoneId),
): OffsetDateTime =
    OffsetDateTime.of(localDate, localTime, offset)

@JvmSynthetic
internal fun LocalDateTime.validOffsetIn(zone: ZoneId): ZoneOffset =
    zone.rules.getValidOffsets(this).firstOrNull()
        ?: throw DateTimeException("해당 시간대에 존재하지 않는 지역 일시입니다. dateTime=$this, zone=$zone")

/**
 * [OffsetTime]을 생성합니다.
 *
 * ```kotlin
 * val offsetTime = offsetTimeOf(12, 59, 59, 100000, ZoneOffset.UTC)
 * ```
 */
fun offsetTimeOf(
    hourOfDay: Int,
    minuteOfHour: Int = 0,
    secondOfMinute: Int = 0,
    nanoOfSeconds: Int = 0,
    offset: ZoneOffset = ZoneOffset.UTC,
): OffsetTime =
    OffsetTime.of(hourOfDay, minuteOfHour, secondOfMinute, nanoOfSeconds, offset)

/**
 * [OffsetTime]을 [Instant]로 변환합니다.
 *
 * ```kotlin
 * val offsetTime = offsetTimeOf(12, 59, 59, 100000, ZoneOffset.UTC)
 * val instant = offsetTime.toInstant()  // 1970-01-01 기준 Instant
 * ```
 *
 * @param baseDate 날짜 정보가 없는 [OffsetTime]에 결합할 기준 날짜 (기본값: epoch day)
 */
fun OffsetTime.toInstant(baseDate: LocalDate = LocalDate.ofEpochDay(0)): Instant =
    atDate(baseDate).toInstant()
