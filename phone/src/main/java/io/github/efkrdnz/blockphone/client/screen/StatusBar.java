package io.github.efkrdnz.blockphone.client.screen;

import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.flashlight.Flashlight;
import io.github.efkrdnz.blockphone.client.settings.PhoneSettings;
import io.github.efkrdnz.blockphone.client.wallpaper.Wallpapers;
import java.util.Locale;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;

/** The same clock and status icons on the phone in hand and the big phone. */
public final class StatusBar {
    private static final int TEXT = 0xFFFFFFFF;
    private static final int MOON = 0xFFCECAFF;
    private static int lastMinute = -1;
    private static String clock = "--:--";

    private StatusBar() {
    }

    public static void draw(DrawContext ctx, TextRenderer textRenderer, PhoneFrame frame) {
        draw(ctx, textRenderer, frame.screenLeft(), frame.screenTop(), frame.screenWidth(), frame.contentTop() - frame.screenTop());
    }

    static void draw(DrawContext ctx, TextRenderer font, PhoneFrame frame, boolean dark) {
        if (frame.modern() && dark) {
            drawSky(ctx, font, frame.screenLeft(), frame.screenTop(), frame.screenWidth(),
                    frame.contentTop() - frame.screenTop(), ModernUi.darkColors(), false);
        } else {
            draw(ctx, font, frame);
        }
    }

    public static void draw(DrawContext ctx, TextRenderer font, int left, int top, int width, int height) {
        if (PhoneAppearance.modern()) {
            drawSky(ctx, font, left, top, width, height, ModernUi.colors(), false);
            return;
        }
        boolean compact = height < PhoneFrame.STATUS_BAR;
        int padding = compact ? 2 : 3;
        int iconY = top + (height - 7) / 2;
        ctx.fill(left, top, left + width, top + height, compact ? 0xFF101018 : 0x99060610);
        ctx.drawText(font, gameTime(), left + padding, iconY, TEXT, false);

        // Battery: always full until batteries are implemented.
        int bx = left + width - padding - 12;
        int by = top + (height - 6) / 2;
        int right = bx;
        if (Flashlight.shining()) {
            right -= 7;
            drawTorch(ctx, right, iconY);
        }
        if (PhoneSettings.get().doNotDisturb) {
            drawMoon(ctx, right - 9, iconY);
        }
        ctx.fill(bx, by, bx + 11, by + 6, TEXT);
        ctx.fill(bx + 11, by + 2, bx + 12, by + 4, TEXT);
        ctx.fill(bx + 1, by + 1, bx + 10, by + 5, 0xFF000000);
        ctx.fill(bx + 2, by + 2, bx + 9, by + 4, 0xFF5BD75B);
    }

    /** On the launcher the wallpaper already covers the entire screen, including this area. */
    public static void drawHome(DrawContext ctx, TextRenderer font, int left, int top, int width, int height) {
        drawSky(ctx, font, left, top, width, height, ModernUi.colors(), true);
    }

    /** The capsule widens for active indicators, keeping both side margins free. */
    private static void drawSky(DrawContext ctx, TextRenderer font, int left, int top, int width, int height,
                                ModernUi.Palette colors, boolean home) {
        boolean compact = height <= 10;
        int padding = compact ? 4 : 6;
        int center = left + width / 2;
        int y = top + (height - 7) / 2;
        boolean torch = Flashlight.shining();
        boolean quiet = PhoneSettings.get().doNotDisturb;
        int pillW = (compact ? 16 : 26) + (quiet ? 6 : 0) + (torch ? 6 : 0);
        int pillH = compact ? 9 : 11;
        int pillX = center - pillW / 2;
        if (!home) ctx.fill(left, top, left + width, top + height, colors.card());
        int ink = home ? Wallpapers.current().foreground(0.04F) : colors.ink();
        PhoneText.drawCenteredFitted(ctx, font, net.minecraft.text.Text.literal(gameTime()),
                left + padding + 13, y, Math.min(27, pillX - left - padding - 1), ink, false);
        ModernUi.round(ctx, pillX, y - (pillH - 7) / 2, pillW, pillH, pillH / 2, colors == ModernUi.darkColors() ? 0xFF020309 : 0xFF080D17);
        if (quiet || torch) {
            int iconX = center - (quiet && torch ? 7 : 3);
            if (quiet) {
                ModernIcons.Symbol.QUIET.draw(ctx, iconX, y, 7, MOON);
                iconX += 9;
            }
            if (torch) {
                ModernIcons.Symbol.TORCH.draw(ctx, iconX - 1, y, 7, 0xFFFFE680);
            }
        } else {
            ModernUi.round(ctx, center + pillW / 2 - 7, y + 2, 3, 3, 1, 0xFF34415C);
        }

        int bx = left + width - padding - 13;
        ModernUi.round(ctx, bx, y, 12, 7, 2, ink);
        ctx.fill(bx + 12, y + 2, bx + 13, y + 5, ink);
        ModernUi.round(ctx, bx + 1, y + 1, 10, 5, 1, 0xFF36C78A);
        // The bars indicate whether there is a live world connection.
        if (MinecraftClient.getInstance().getNetworkHandler() != null) {
            for (int i = 0; i < 3; i++) {
                int x = bx - 11 + i * 3;
                ModernUi.round(ctx, x, y + 4 - i * 2, 2, 3 + i * 2, 1, ink);
            }
        }
    }

    /** The crescent indicates that Do Not Disturb is silencing alerts. */
    private static void drawMoon(DrawContext ctx, int x, int y) {
        ctx.fill(x + 2, y, x + 4, y + 1, MOON);
        ctx.fill(x + 1, y + 1, x + 3, y + 2, MOON);
        ctx.fill(x, y + 2, x + 3, y + 4, MOON);
        ctx.fill(x + 1, y + 4, x + 4, y + 5, MOON);
        ctx.fill(x + 6, y + 4, x + 7, y + 5, MOON);
        ctx.fill(x + 2, y + 5, x + 7, y + 6, MOON);
        ctx.fill(x + 3, y + 6, x + 6, y + 7, MOON);
    }

    /** A little lit torch, while the flashlight is on. */
    static void drawTorch(DrawContext ctx, int x, int y) {
        ctx.fill(x, y, x + 5, y + 2, 0xFFFFE680);
        ctx.fill(x + 1, y + 2, x + 4, y + 3, TEXT);
        ctx.fill(x + 2, y + 3, x + 3, y + 7, TEXT);
    }

    /** The world's time of day as HH:MM, where tick 0 is 06:00. */
    private static String gameTime() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null) {
            return "--:--";
        }
        int ticks = Math.floorMod(client.world.getTimeOfDay(), 24000);
        int minute = (ticks * 60 / 1000 + 6 * 60) % (24 * 60);
        if (minute != lastMinute) {
            clock = String.format(Locale.ROOT, "%02d:%02d", minute / 60, minute % 60);
            lastMinute = minute;
        }
        return clock;
    }
}
