package io.github.efkrdnz.blocksocial.client.ui;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.util.Identifier;
import org.jetbrains.annotations.Nullable;

/** A one-time block position. The message remains readable as ordinary chat text. */
public record SharedLocation(int x, int y, int z, Identifier dimension) {
    private static final Pattern MESSAGE = Pattern.compile(
            "X: (-?\\d{1,8}) Y: (-?\\d{1,8}) Z: (-?\\d{1,8}) \\[([a-z0-9_.-]+:[a-z0-9_./-]+)]");

    public String coordinates() {
        return "X: " + x + " Y: " + y + " Z: " + z;
    }

    public String message() {
        return coordinates() + " [" + dimension + "]";
    }

    @Nullable
    public static SharedLocation parse(String message) {
        if (!message.startsWith("X: ") || !message.endsWith("]")) {
            return null;
        }
        Matcher m = MESSAGE.matcher(message);
        if (!m.matches()) {
            return null;
        }
        Identifier dimension = Identifier.tryParse(m.group(4));
        return dimension == null ? null : new SharedLocation(Integer.parseInt(m.group(1)),
                Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)), dimension);
    }
}
