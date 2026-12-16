package io.github.efkrdnz.blockphone.example;

import io.github.efkrdnz.blockphone.client.api.PhoneApps;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

/**
 * Registers the example "Pinger" app. Everything an addon needs is in
 * {@code io.github.efkrdnz.blockphone.client.api}; screens can extend
 * {@code io.github.efkrdnz.blockphone.client.screen.ScrollingAppScreen} or {@code AppScreen}.
 */
public class ExampleApp implements ClientModInitializer {
    public static final String MOD_ID = "blockphone_example";
    public static final Identifier APP_ID = id("pinger");

    public static Identifier id(String path) {
        return Identifier.of(MOD_ID, path);
    }

    @Override
    public void onInitializeClient() {
        PhoneApps.builder(APP_ID, Text.translatable("app.blockphone_example.pinger"), id("textures/gui/app/pinger.png"))
                // The big phone (mouse). Gets the home screen, to go back to.
                .screen(PingerScreen::new)
                // The phone in hand (arrow keys, Enter, Backspace).
                .handheld(PingerHandheldView::new)
                // Red number on the icon: pings not seen yet.
                .badge(() -> PingerState.unseen)
                // Posts notifications, so Settings > Notifications has a switch for it.
                .notifications()
                // Its own page in Settings > Apps.
                .settings(PingerSettingsScreen::new)
                .register();
        PhoneApps.builder(id("timing"), Text.translatable("app.blockphone_example.timing"), id("textures/gui/app/timing.png"))
                .game()
                .screen(TimingScreen::new)
                .register();
        // The description in the App Store comes from the language key
        // app.blockphone_example.pinger.description; the wallpaper in
        // textures/gui/wallpaper/ shows up in Settings > Wallpaper on its own.
    }
}
