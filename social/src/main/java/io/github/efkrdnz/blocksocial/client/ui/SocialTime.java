package io.github.efkrdnz.blocksocial.client.ui;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import net.minecraft.text.Text;

public final class SocialTime {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM");
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");

    private SocialTime() {
    }

    /** Short age, such as "now", "5m", "3h", "2d", then the date. */
    public static Text ago(long millis) {
        long seconds = Math.max(0, (System.currentTimeMillis() - millis) / 1000);
        if (seconds < 60) {
            return Text.translatable("social.blocksocial.time.now");
        }
        if (seconds < 3600) {
            return Text.translatable("social.blocksocial.time.minutes", seconds / 60);
        }
        if (seconds < 86400) {
            return Text.translatable("social.blocksocial.time.hours", seconds / 3600);
        }
        if (seconds < 7 * 86400) {
            return Text.translatable("social.blocksocial.time.days", seconds / 86400);
        }
        return Text.literal(DATE.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())));
    }

    /** Clock time of a message, such as "17:48". */
    public static String clock(long millis) {
        return CLOCK.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()));
    }
}
