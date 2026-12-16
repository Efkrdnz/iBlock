package io.github.efkrdnz.blockphone.client.browser;

import io.github.efkrdnz.blockphone.BlockPhone;
import io.github.efkrdnz.blockphone.client.api.HandheldView;
import io.github.efkrdnz.blockphone.client.api.PhoneApps;
import io.github.efkrdnz.blockphone.client.browser.cef.BrowserEngine;
import io.github.efkrdnz.blockphone.client.screen.PlaceholderAppScreen;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.jetbrains.annotations.Nullable;

/**
 * Registers the Browser. It runs Chromium through the MCEF mod, which is optional: without it
 * the app says how to get it, and no class that touches MCEF is loaded.
 */
public final class BrowserApp {
    public static final String MCEF = "mcef";

    private BrowserApp() {
    }

    public static boolean engineInstalled() {
        return FabricLoader.getInstance().isModLoaded(MCEF);
    }

    public static void register(Identifier icon) {
        boolean engine = engineInstalled();
        if (engine) {
            BrowserEngine.init();
        }
        Text title = Text.translatable("app.blockphone.browser");
        PhoneApps.builder(BlockPhone.id("browser"), title, icon)
                .screen(home -> engine ? BrowserEngine.screen(home)
                        : new PlaceholderAppScreen(title, icon, Text.translatable("browser.blockphone.no_engine"), home, 0xFF3A6FC4))
                .handheld(() -> engine ? BrowserEngine.handheld() : new NoEngineView())
                .settings(BrowserSettingsScreen::new)
                .register();
    }

    /**
     * Opens the Browser on {@code target} with a photo or video from the gallery ready to post, or
     * returns null without MCEF.
     */
    public static @Nullable Screen share(Screen parent, Path file, ShareTarget target) {
        return engineInstalled() ? BrowserEngine.share(parent, file, target) : null;
    }

    /**
     * Opens {@code url} in a new tab of the Browser, as when a link is tapped in another app. Without
     * MCEF this is the screen saying how to get the Browser working.
     */
    public static Screen open(Screen parent, String url) {
        if (engineInstalled()) {
            return BrowserEngine.open(parent, url);
        }
        return new PlaceholderAppScreen(Text.translatable("app.blockphone.browser"), BlockPhone.id("textures/gui/app/browser.png"),
                Text.translatable("browser.blockphone.no_engine"), parent, 0xFF3A6FC4);
    }

    /** The phone in hand without MCEF. */
    private static final class NoEngineView implements HandheldView {
        @Override
        public void render(DrawContext ctx, int width, int height) {
            var font = MinecraftClient.getInstance().textRenderer;
            ctx.fill(0, 0, width, height, 0xFF15151C);
            int y = 12;
            for (OrderedText line : font.wrapLines(Text.translatable("browser.blockphone.no_engine_short"), width - 8)) {
                ctx.drawText(font, line, (width - font.getWidth(line)) / 2, y, 0xFF9090A0, false);
                y += 10;
            }
        }
    }
}
