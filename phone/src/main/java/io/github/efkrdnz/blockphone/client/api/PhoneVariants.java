package io.github.efkrdnz.blockphone.client.api;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import net.minecraft.util.Identifier;
import org.jetbrains.annotations.Nullable;

/**
 * Selects a factory once per opening. Custom PhoneApp implementations may use
 * this class directly. Resolution never calls factories to test whether they match.
 */
public final class PhoneVariants<T> {
    private final Map<PhoneTarget, T> values = new HashMap<>();

    public PhoneVariants<T> add(PhoneTarget target, T value) {
        if (values.putIfAbsent(Objects.requireNonNull(target), Objects.requireNonNull(value)) != null) {
            throw new IllegalArgumentException("Duplicate phone variant for " + target);
        }
        return this;
    }

    /** Pair first, then OS, then model, then the original factory. */
    public @Nullable T resolve(Identifier os, Identifier model, @Nullable T fallback) {
        if (values.isEmpty()) {
            return fallback;
        }
        T value = values.get(PhoneTarget.both(os, model));
        if (value == null) {
            value = values.get(PhoneTarget.forOs(os));
        }
        if (value == null) {
            value = values.get(PhoneTarget.forModel(model));
        }
        return value != null ? value : fallback;
    }

    public @Nullable T current(@Nullable T fallback) {
        return values.isEmpty() ? fallback : resolve(PhoneAppearance.os(), PhoneAppearance.model(), fallback);
    }
}
