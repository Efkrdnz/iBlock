package io.github.efkrdnz.blockphone.client.notes;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;

/** Short dates for the notes list: the time today, the day and month this year, else the full date. */
final class NoteTime {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM yyyy");

    private NoteTime() {
    }

    static String format(long millis) {
        ZonedDateTime time = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault());
        LocalDate today = LocalDate.now();
        if (time.toLocalDate().equals(today)) {
            return TIME.format(time);
        }
        return time.getYear() == today.getYear() ? DAY.format(time) : DATE.format(time);
    }
}
