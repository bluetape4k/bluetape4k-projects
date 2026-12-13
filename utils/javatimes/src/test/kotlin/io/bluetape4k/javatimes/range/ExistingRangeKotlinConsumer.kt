package io.bluetape4k.javatimes.range

import java.time.Duration
import java.time.LocalDateTime

fun existingKotlinConsumer(): String {
    val start = LocalDateTime.of(2024, 1, 1, 0, 0)
    val end = start.plusDays(2)
    temporalClosedProgressionOf(start, end, Duration.ofDays(1)).last
    temporalOpenedProgression(start, end, Duration.ofDays(1)).first
    return "existing-consumer-ok"
}
