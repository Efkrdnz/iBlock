package io.github.efkrdnz.blockphone.client.api;

import java.util.Objects;
import net.minecraft.util.Identifier;
import org.jetbrains.annotations.Nullable;

/** A variant applies to an OS, a phone model, or exactly one combination of the two. */
public record PhoneTarget(@Nullable Identifier os, @Nullable Identifier model) {
    public PhoneTarget {
        if (os == null && model == null) {
            throw new IllegalArgumentException("Use the ordinary factory for the default view");
        }
    }

    public static PhoneTarget forOs(Identifier os) {
        return new PhoneTarget(Objects.requireNonNull(os), null);
    }

    public static PhoneTarget forModel(Identifier model) {
        return new PhoneTarget(null, Objects.requireNonNull(model));
    }

    public static PhoneTarget both(Identifier os, Identifier model) {
        return new PhoneTarget(Objects.requireNonNull(os), Objects.requireNonNull(model));
    }
}
