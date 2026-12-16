package io.github.efkrdnz.blockphone.client.api;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import io.github.efkrdnz.blockphone.client.app.HomeLayout;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.jetbrains.annotations.Nullable;

/** Registry of home screen apps, kept in registration order. */
public final class PhoneApps {
    private static final Map<Identifier, PhoneApp> APPS = new LinkedHashMap<>();

    private PhoneApps() {
    }

    public static PhoneApp register(PhoneApp app) {
        if (APPS.putIfAbsent(app.id(), app) != null) {
            throw new IllegalArgumentException("Duplicate phone app id: " + app.id());
        }
        return app;
    }

    /** Starts building an app; finish with {@link PhoneAppBuilder#register()}. */
    public static PhoneAppBuilder builder(Identifier id, Text name, Identifier icon) {
        return new PhoneAppBuilder(id, name, icon);
    }

    /** Shortcut for apps that are just a screen. */
    public static PhoneApp register(Identifier id, Text name, Identifier icon, Function<Screen, Screen> factory) {
        return register(id, name, icon, factory, null);
    }

    /** Shortcut for apps with a screen and a view for the phone in hand. */
    public static PhoneApp register(Identifier id, Text name, Identifier icon, Function<Screen, Screen> factory,
                                    @Nullable Supplier<HandheldView> handheld) {
        return register(id, name, icon, factory, handheld, () -> 0);
    }

    /** Shortcut for apps with a screen, an optional hand view and a badge count. */
    public static PhoneApp register(Identifier id, Text name, Identifier icon, Function<Screen, Screen> factory,
                                    @Nullable Supplier<HandheldView> handheld, IntSupplier badge) {
        return register(new PhoneApp() {
            @Override
            public Identifier id() {
                return id;
            }

            @Override
            public Text name() {
                return name;
            }

            @Override
            public Identifier icon() {
                return icon;
            }

            @Override
            public Screen open(Screen home) {
                return factory.apply(home);
            }

            @Override
            public HandheldView createHandheldView() {
                return handheld == null ? null : handheld.get();
            }

            @Override
            public int badge() {
                return badge.getAsInt();
            }
        });
    }

    /** Every registered app, in registration order, whether on the home screen or not. */
    public static List<PhoneApp> all() {
        return Collections.unmodifiableList(new ArrayList<>(APPS.values()));
    }

    @Nullable
    public static PhoneApp get(Identifier id) {
        return APPS.get(id);
    }

    /** The apps on the player's home screen, in the player's order. */
    public static List<PhoneApp> home() {
        return HomeLayout.apps();
    }

    /** Screenshot textures following the default {@link PhoneApp#screenshots()} convention. */
    public static List<Identifier> screenshotsFor(Identifier app) {
        String folder = "textures/gui/app_screenshots/" + app.getPath();
        return MinecraftClient.getInstance().getResourceManager()
                .findResources(folder, id -> id.getNamespace().equals(app.getNamespace()) && id.getPath().endsWith(".png"))
                .keySet().stream().sorted(Comparator.comparing(Identifier::getPath)).toList();
    }
}
