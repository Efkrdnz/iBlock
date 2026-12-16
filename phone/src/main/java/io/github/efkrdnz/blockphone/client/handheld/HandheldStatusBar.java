package io.github.efkrdnz.blockphone.client.handheld;

import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.screen.StatusBar;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;

/** The compact status bar leaves 140 pixels for the app. */
final class HandheldStatusBar {
    static final int HEIGHT = 10;

    private HandheldStatusBar() {
    }

    static void draw(DrawContext ctx, int width, boolean home) {
        var font = MinecraftClient.getInstance().textRenderer;
        if (!PhoneAppearance.modern()) {
            StatusBar.draw(ctx, font, 0, 0, width, HEIGHT);
            return;
        }

        // Sky renders at 3x. Use two texture pixels per status unit, keeping the
        // full-size row's proportions without changing the home or pointer layout.
        var matrices = ctx.getMatrices();
        matrices.push();
        matrices.scale(2 / 3F, 2 / 3F, 1);
        if (home) StatusBar.drawHome(ctx, font, 0, 0, width * 3 / 2, HEIGHT * 3 / 2);
        else StatusBar.draw(ctx, font, 0, 0, width * 3 / 2, HEIGHT * 3 / 2);
        matrices.pop();
    }
}
