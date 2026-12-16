package io.github.efkrdnz.blockphone.client.api;

import java.util.List;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.jetbrains.annotations.Nullable;

/**
 * An app on the phone's home screen. Other mods (such as BlockSocial) add apps by
 * calling {@link PhoneApps#register(PhoneApp)} from their client entrypoint.
 */
public interface PhoneApp {
    /** Unique id, e.g. {@code blockphone:camera}. */
    Identifier id();

    /** Games use the same store and availability rules, and launch from the Games folder. */
    default boolean isGame() {
        return false;
    }

    /** Name shown under the icon. */
    Text name();

    /** 16x16 pixel-art icon texture, drawn at 2x on the home screen. */
    Identifier icon();

    /** Explicit icon for this OS/model, ahead of built-in artwork. Null keeps the system default. */
    default @Nullable Identifier variantIcon() {
        return null;
    }

    /**
     * Creates the screen shown when the app is tapped.
     *
     * @param home the home screen, to return to when the app closes
     * @return the app's screen, or null to close the phone (for apps that take over
     *     the game view, like the camera)
     */
    @Nullable
    Screen open(Screen home);

    /**
     * The app as shown on the phone in hand, or null to open {@link #open} full screen
     * when it is selected there.
     */
    @Nullable
    default HandheldView createHandheldView() {
        return null;
    }

    /** Number shown in a red badge on the app icon (unread messages, say); 0 for none. */
    default int badge() {
        return 0;
    }

    /**
     * Short description for the App Store. By default the language key
     * {@code app.<namespace>.<path>.description}, or empty if it has none.
     */
    default Text description() {
        return Text.translatableWithFallback("app." + id().getNamespace() + "." + id().getPath() + ".description", "");
    }

    /**
     * Screenshots for the App Store. By default every PNG in
     * {@code assets/<namespace>/textures/gui/app_screenshots/<path>/}, by file name.
     */
    default List<Identifier> screenshots() {
        return PhoneApps.screenshotsFor(id());
    }

    /** Id of the mod the app comes from, shown in the App Store; by default the id's namespace. */
    default String modId() {
        return id().getNamespace();
    }

    /**
     * The app's own page in Settings, or null if it has none. Shown under "Apps" in the
     * Settings app; {@code parent} is the Settings screen, to return to.
     */
    @Nullable
    default Screen createSettingsScreen(Screen parent) {
        return null;
    }

    /** Whether the app posts notifications, so Settings offers a switch for them. */
    default boolean hasNotifications() {
        return false;
    }

    /**
     * Whether this player may have the app right now. An app that isn't available is hidden
     * from the home screen, the App Store and Settings. Ordinary apps appear on Home on
     * first unlock. Addon games are offered in the Store until installed.
     */
    default boolean available() {
        return true;
    }

    /** Whether the player may take the app off the home screen. Settings and the App Store cannot be. */
    default boolean removable() {
        return true;
    }
}
