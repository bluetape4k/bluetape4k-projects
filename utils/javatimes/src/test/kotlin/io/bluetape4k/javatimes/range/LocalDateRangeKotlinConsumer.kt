package io.bluetape4k.javatimes.range

import java.time.LocalDate
import java.time.Period

fun localDateKotlinConsumer(): String {
    val start = LocalDate.of(2024, 1, 1)
    val end = LocalDate.of(2024, 1, 4)
    val closed = localDateClosedRangeOf(start, end)
    val opened = localDateOpenedRangeOf(start, end, Period.ofDays(2))
    check(closed.start == start && opened.endExclusive == end && opened.step == Period.ofDays(2))
    check(closed.toList() == listOf(start, start.plusDays(1), start.plusDays(2), end))
    return "localdate-consumer-ok"
}
