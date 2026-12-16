package io.github.efkrdnz.blockphone.client.browser.cef;

import io.github.efkrdnz.blockphone.client.api.HandheldView;
import io.github.efkrdnz.blockphone.client.browser.ShareTarget;
import java.nio.file.Path;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.gui.screen.Screen;

/**
 * The only way into the classes that use MCEF. {@code BrowserApp} calls these only when MCEF is
 * installed, so without it none of them is ever loaded.
 */
public final class BrowserEngine {
    private BrowserEngine() {
    }

    public static void init() {
        // Leaving the world stops the page (and its sound); it comes back on the next opening.
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(PhoneBrowser::close));
    }

    public static Screen screen(Screen parent) {
        return new BrowserScreen(parent);
    }

    /** Opens the Browser on {@code target} with {@code file} (a photo or video) ready to upload. */
    public static Screen share(Screen parent, Path file, ShareTarget target) {
        PhoneBrowser.share(file, target);
        return new BrowserScreen(parent);
    }

    /** Opens the Browser on {@code url} in a new tab. */
    public static Screen open(Screen parent, String url) {
        PhoneBrowser.newTab().load(url);
        return new BrowserScreen(parent);
    }

    public static HandheldView handheld() {
        return new BrowserHandheldView();
    }

    public static void clearCookies() {
        PhoneBrowser.clearCookies();
    }
}
