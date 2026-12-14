package io.bluetape4k.javatimes.range;

import java.time.LocalDate;
import java.time.Period;

public final class LocalDateRangeJavaConsumer {
    public static String run() {
        LocalDate start = LocalDate.of(2024, 1, 1);
        LocalDate end = LocalDate.of(2024, 1, 4);
        LocalDateClosedRange closed = LocalDateRangeKt.localDateClosedRangeOf(start, end, Period.ofDays(1));
        LocalDateOpenedRange opened = LocalDateRangeKt.localDateOpenedRangeOf(start, end, Period.ofDays(2));
        new LocalDateClosedRange(start, end, Period.ofDays(1));
        new LocalDateOpenedRange(start, end, Period.ofDays(1));
        if (!closed.getStart().equals(start) || !opened.getEndExclusive().equals(end)
                || !opened.getStep().equals(Period.ofDays(2))) {
            throw new AssertionError("LocalDate range getter linkage failed");
        }
        return "localdate-consumer-ok";
    }
}
