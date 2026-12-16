package io.github.efkrdnz.blockphone.client.api;

import java.util.Objects;
import java.util.function.Function;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.jetbrains.annotations.Nullable;

/**
 * Builds and registers an app without writing a {@link PhoneApp} class:
 *
 * <pre>{@code
 * PhoneApps.builder(MyMod.id("notes2"), Text.translatable("app.mymod.notes2"), MyMod.id("textures/gui/app/notes2.png"))
 *         .screen(NotesScreen::new)
 *         .handheld(NotesHandheldView::new)
 *         .badge(() -> unread)
 *         .notifications()
 *         .settings(NotesSettingsScreen::new)
 *         .register();
 * }</pre>
 */
public final class PhoneAppBuilder {
    private final PhoneVariants<Function<Screen, Screen>> screens = new PhoneVariants<>();
    private final PhoneVariants<Supplier<HandheldView>> handViews = new PhoneVariants<>();
    private final PhoneVariants<Function<Screen, Screen>> settingsPages = new PhoneVariants<>();
    private final PhoneVariants<Identifier> icons = new PhoneVariants<>();
    private final Identifier id;
    private final Text name;
    private final Identifier icon;
    private Function<Screen, Screen> screen;
    @Nullable
    private Supplier<HandheldView> handheld;
    private IntSupplier badge = () -> 0;
    private java.util.function.BooleanSupplier available = () -> true;
    @Nullable
    private Text description;
    private boolean notifications;
    private boolean game;
    @Nullable
    private Function<Screen, Screen> settings;

    /** Offer this app in the store and group it under Games once installed. */
    public PhoneAppBuilder game() {
        game = true;
        return this;
    }

    PhoneAppBuilder(Identifier id, Text name, Identifier icon) {
        this.id = id;
        this.name = name;
        this.icon = icon;
    }

    /** The full-screen app; gets the home screen to return to. Return null to close the phone. */
    public PhoneAppBuilder screen(Function<Screen, Screen> factory) {
        this.screen = factory;
        return this;
    }

    /** The view on the phone in hand. Without one, selecting the app opens the full screen. */
    public PhoneAppBuilder handheld(Supplier<HandheldView> factory) {
        this.handheld = factory;
        return this;
    }

    /** The number in the red badge on the icon. */
    public PhoneAppBuilder badge(IntSupplier badge) {
        this.badge = badge;
        return this;
    }

    /** App Store description; by default the language key {@code app.<namespace>.<path>.description}. */
    /** Hides the app while this is false; see {@link PhoneApp#available()}. */
    public PhoneAppBuilder available(java.util.function.BooleanSupplier available) {
        this.available = available;
        return this;
    }

    public PhoneAppBuilder description(Text description) {
        this.description = description;
        return this;
    }

    /** The app posts {@link PhoneNotifications}: Settings shows a switch for them. */
    public PhoneAppBuilder notifications() {
        this.notifications = true;
        return this;
    }

    /** The app's page in Settings; gets the Settings screen to return to. */
    public PhoneAppBuilder settings(Function<Screen, Screen> factory) {
        this.settings = factory;
        return this;
    }

    /** Add an alternate full-size screen without replacing the required default. */
    public PhoneAppBuilder screen(PhoneTarget target, Function<Screen, Screen> factory) {
        screens.add(target, factory);
        return this;
    }

    /** Add an alternate in-hand view. Resolution is independent of the full-size screen. */
    public PhoneAppBuilder handheld(PhoneTarget target, Supplier<HandheldView> factory) {
        handViews.add(target, factory);
        return this;
    }

    /** Add a settings page for a particular phone or OS. */
    public PhoneAppBuilder settings(PhoneTarget target, Function<Screen, Screen> factory) {
        settingsPages.add(target, factory);
        return this;
    }

    /** 16x16 texture for a particular presentation. */
    public PhoneAppBuilder icon(PhoneTarget target, Identifier texture) {
        icons.add(target, texture);
        return this;
    }

    public PhoneApp register() {
        Objects.requireNonNull(screen, "screen");
        return PhoneApps.register(new PhoneApp() {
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
                return icons.current(icon);
            }

            @Override
            public Identifier variantIcon() {
                return icons.current(null);
            }

            @Override
            public Screen open(Screen home) {
                return screens.current(screen).apply(home);
            }

            @Override
            public HandheldView createHandheldView() {
                var factory = handViews.current(handheld);
                return factory == null ? null : factory.get();
            }

            @Override
            public boolean isGame() {
                return game;
            }

            @Override
            public boolean available() {
                return available.getAsBoolean();
            }

            @Override
            public int badge() {
                return badge.getAsInt();
            }

            @Override
            public Text description() {
                return description != null ? description : PhoneApp.super.description();
            }

            @Override
            public boolean hasNotifications() {
                return notifications;
            }

            @Override
            public Screen createSettingsScreen(Screen parent) {
                var factory = settingsPages.current(settings);
                return factory == null ? null : factory.apply(parent);
            }
        });
    }
}
