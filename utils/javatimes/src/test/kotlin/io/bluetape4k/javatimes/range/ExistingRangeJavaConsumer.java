package io.bluetape4k.javatimes.range;

import java.time.Duration;
import java.time.LocalDateTime;

public final class ExistingRangeJavaConsumer {
    public static String run() {
        LocalDateTime start = LocalDateTime.of(2024, 1, 1, 0, 0);
        LocalDateTime end = start.plusDays(2);
        TemporalClosedProgressionKt.temporalClosedProgressionOf(start, end, Duration.ofDays(1));
        TemporalOpenedProgressionKt.temporalOpenedProgression(start, end, Duration.ofDays(1));
        TemporalClosedProgression.fromClosedRange(start, end, Duration.ofDays(1));
        TemporalOpenedProgression.fromOpendRange(start, end, Duration.ofDays(1));
        new TemporalClosedRange<>(start, end);
        new TemporalOpenedRange<>(start, end);
        return "existing-consumer-ok";
    }
}
