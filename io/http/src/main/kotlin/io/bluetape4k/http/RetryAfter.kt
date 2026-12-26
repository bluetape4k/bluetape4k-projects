package io.bluetape4k.http

import java.time.Clock
import java.time.DateTimeException
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset.UTC
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.time.format.TextStyle
import java.util.Locale

internal const val RETRY_AFTER_HEADER = "Retry-After"

private fun httpDateFormat(pattern: String): DateTimeFormatter =
    DateTimeFormatter.ofPattern(pattern, Locale.US).withResolverStyle(ResolverStyle.STRICT)

private val imfDate = httpDateFormat("EEE, dd MMM uuuu HH:mm:ss 'GMT'")
private val asctimeDate = httpDateFormat("EEE MMM ppd HH:mm:ss uuuu")
private val shortYearDate = httpDateFormat("dd-MMM-uu HH:mm:ss 'GMT'")

/**
 * [RFC 9110](https://www.rfc-editor.org/rfc/rfc9110.html#section-10.2.3)의 Retry-After를 대기 시간으로 변환합니다.
 *
 * [value]가 부호 없는 정수 초이면 그대로 사용하고 HTTP 날짜이면 [clock]의 현재 시각을 뺍니다.
 * 과거는 [Duration.ZERO], 누락·형식 오류·Long 범위 초과는 null입니다.
 * 실제 대기나 재시도는 수행하지 않으며 최대 대기 시간은 호출자가 결정합니다.
 *
 * ```kotlin
 * val delay = parseRetryAfterOrNull("120") // Duration.ofMinutes(2)
 * ```
 */
fun parseRetryAfterOrNull(value: String?, clock: Clock = Clock.systemUTC()): Duration? {
    val text = value?.trim(' ', '\t') ?: return null
    return if (text.all { it in '0'..'9' }) {
        text.toLongOrNull()?.let(Duration::ofSeconds)
    } else {
        val now = clock.instant()
        parseHttpDate(text, now)?.let { Duration.between(now, it).coerceAtLeast(Duration.ZERO) }
    }
}

private fun parseHttpDate(text: String, now: Instant): Instant? = try {
    val deadline = when {
        text.length == 29 && text[3] == ',' -> LocalDateTime.parse(text, imfDate)
        text.length == 24                   -> LocalDateTime.parse(text, asctimeDate)
        text.length in 30..33               -> parseRfc850(text, now)
        else                                 -> null
    }
    deadline?.toInstant(UTC)
} catch (_: DateTimeException) {
    null
}

/** RFC 850의 두 자리 연도는 현재 시각에서 50년을 초과하는 미래가 되지 않게 해석한다. */
private fun parseRfc850(text: String, now: Instant): LocalDateTime {
    val suffix = LocalDateTime.parse(text.substringAfter(", "), shortYearDate)
    val limit = LocalDateTime.ofInstant(now, UTC).plusYears(50)
    val candidate = limit.year - Math.floorMod(limit.year - suffix.year, 100)
    val year = if (suffix.withYear(candidate) > limit) candidate - 100 else candidate
    val date = suffix.withYear(year)
    if (date.dayOfMonth != suffix.dayOfMonth ||
        date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.US) != text.substringBefore(", ")
    ) {
        throw DateTimeException("유효하지 않은 RFC 850 날짜")
    }
    return date
}
