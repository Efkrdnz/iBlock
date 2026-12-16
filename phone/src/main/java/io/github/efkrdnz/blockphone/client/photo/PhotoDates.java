package io.github.efkrdnz.blockphone.client.photo;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

public final class PhotoDates {
    private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm");

    private PhotoDates() {
    }

    /** The time in the player's own time zone, e.g. "4 Dec 2026, 17:48". */
    public static String format(OffsetDateTime time) {
        return FORMAT.format(time.atZoneSameInstant(ZoneId.systemDefault()));
    }
}
