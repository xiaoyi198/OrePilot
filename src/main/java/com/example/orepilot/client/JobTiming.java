package com.example.orepilot.client;

import java.time.*;
import java.time.format.*;
import java.util.Locale;

final class JobTiming {
    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)
                    .withResolverStyle(ResolverStyle.STRICT);

    /** An empty string means immediate. Absolute times use the client's local time zone. */
    static Instant next(String input, ZonedDateTime now) {
        String text = input == null ? "" : input.trim();
        if (text.isEmpty()) return now.toInstant();
        if (text.startsWith("+")) {
            int delay = Integer.parseInt(text.substring(1));
            if (delay < 0 || delay > 10080) throw new IllegalArgumentException("delay");
            return now.plusMinutes(delay).toInstant();
        }
        var time = LocalTime.parse(text, TIME);
        var candidate = now.toLocalDate().atTime(time).atZone(now.getZone());
        if (candidate.isBefore(now.truncatedTo(java.time.temporal.ChronoUnit.MINUTES)))
            candidate = candidate.plusDays(1);
        return candidate.toInstant();
    }

    static String stamp(long millis) {
        return Instant.ofEpochMilli(millis)
                .atZone(ZoneId.systemDefault())
                .format(DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.ROOT));
    }

    static String display(long millis) {
        return Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(TIME);
    }

    private JobTiming() {}
}
