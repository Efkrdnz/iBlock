package io.github.efkrdnz.blocktech.client;

import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import net.minecraft.util.math.random.Random;

/** What every live feed shares: the phone held sideways, the viewfinder marks, static, the clock. */
public final class FeedChrome {
    static final int BEZEL = 0xFF101014;
    static final int OUTSIDE = 0xE0000000;
    public static final int GREEN = 0xFF7CFFA0;
    private static final Random NOISE = Random.create();

    private FeedChrome() {
    }

    /** The picture's place on screen: {x, y, width, height}, 16:9, leaving room for a help line. */
    public static int[] viewport(int width, int height) {
        int vw = Math.min(width - 40, (height - 64) * 16 / 9);
        int vh = vw * 9 / 16;
        return new int[]{(width - vw) / 2, (height - vh) / 2, vw, vh};
    }

    public static void bezel(DrawContext ctx, int width, int height, int vx, int vy, int vw, int vh) {
        bezel(ctx, width, height, vx, vy, vw, vh, OUTSIDE);
    }

    static void bezel(DrawContext ctx, int width, int height, int vx, int vy, int vw, int vh, int outside) {
        ctx.fill(0, 0, width, vy - 8, outside);
        ctx.fill(0, vy + vh + 8, width, height, outside);
        ctx.fill(0, vy - 8, vx - 14, vy + vh + 8, outside);
        ctx.fill(vx + vw + 14, vy - 8, width, vy + vh + 8, outside);
        if (PhoneAppearance.modern()) {
            int rim = 0xFF101827;
            // Paint only outside the feed. The live world is already present in the viewport.
            ctx.fill(vx - 14, vy - 8, vx + vw + 14, vy, outside);
            ctx.fill(vx - 14, vy + vh, vx + vw + 14, vy + vh + 8, outside);
            ModernUi.round(ctx, vx - 14, vy - 8, vw + 28, 8, 4, rim);
            ModernUi.round(ctx, vx - 14, vy + vh, vw + 28, 8, 4, rim);
            ctx.fill(vx - 14, vy - 4, vx, vy + vh + 4, rim);
            ctx.fill(vx + vw, vy - 4, vx + vw + 14, vy + vh + 4, rim);
            ctx.fill(vx, vy - 4, vx + vw, vy, rim);
            ctx.fill(vx, vy + vh, vx + vw, vy + vh + 4, rim);
            ModernUi.stroke(ctx, vx - 14, vy - 8, vw + 28, vh + 16, 6, 0xFF5D7392);
            ModernUi.round(ctx, vx - 10, vy + vh / 2 - 3, 6, 6, 3, 0xFF344864);
            ModernUi.round(ctx, vx - 9, vy + vh / 2 - 2, 3, 3, 1, 0xFF87BFE2);
            ModernUi.round(ctx, vx + vw + 6, vy + vh / 2 - 16, 2, 32, 1, 0xFFD8E1F3);
            return;
        }
        ctx.fill(vx - 14, vy - 8, vx + vw + 14, vy, BEZEL);
        ctx.fill(vx - 14, vy + vh, vx + vw + 14, vy + vh + 8, BEZEL);
        ctx.fill(vx - 14, vy, vx, vy + vh, BEZEL);
        ctx.fill(vx + vw, vy, vx + vw + 14, vy + vh, BEZEL);
        ctx.fill(vx - 9, vy + vh / 2 - 3, vx - 4, vy + vh / 2 + 3, 0xFF2A2A34); // front camera dot
    }

    public static void titleBar(DrawContext ctx, int vx, int vy, int vw) {
        if (PhoneAppearance.modern()) ModernUi.round(ctx, vx, vy, vw, 14, 5, 0xDC101D34);
        else ctx.fill(vx, vy, vx + vw, vy + 14, 0x90000000);
    }

    public static void liveDot(DrawContext ctx, int vx, int vy) {
        if (PhoneAppearance.modern()) ModernUi.round(ctx, vx + 5, vy + 4, 6, 6, 3, 0xFFFF4268);
        else ctx.fill(vx + 5, vy + 4, vx + 11, vy + 10, 0xFFE03030);
    }

    public static void brackets(DrawContext ctx, int vx, int vy, int vw, int vh) {
        int m = 8;
        int l = 12;
        int c = 0xC0FFFFFF;
        ctx.fill(vx + m, vy + m + 14, vx + m + l, vy + m + 15, c);
        ctx.fill(vx + m, vy + m + 14, vx + m + 1, vy + m + 14 + l, c);
        ctx.fill(vx + vw - m - l, vy + m + 14, vx + vw - m, vy + m + 15, c);
        ctx.fill(vx + vw - m - 1, vy + m + 14, vx + vw - m, vy + m + 14 + l, c);
        ctx.fill(vx + m, vy + vh - m - 1, vx + m + l, vy + vh - m, c);
        ctx.fill(vx + m, vy + vh - m - l, vx + m + 1, vy + vh - m, c);
        ctx.fill(vx + vw - m - l, vy + vh - m - 1, vx + vw - m, vy + vh - m, c);
        ctx.fill(vx + vw - m - 1, vy + vh - m - l, vx + vw - m, vy + vh - m, c);
    }

    public static void staticNoise(DrawContext ctx, int vx, int vy, int vw, int vh) {
        ctx.fill(vx, vy, vx + vw, vy + vh, 0xFF202024);
        int cell = 3;
        for (int y = vy; y < vy + vh; y += cell) {
            for (int x = vx; x < vx + vw; x += cell) {
                int v = NOISE.nextInt(120) + 40;
                ctx.fill(x, y, Math.min(x + cell, vx + vw), Math.min(y + cell, vy + vh), 0xFF000000 | v << 16 | v << 8 | v);
            }
        }
    }

    public static String clock(MinecraftClient client) {
        long time = client.world == null ? 0 : client.world.getTimeOfDay();
        long day = time / 24000 + 1;
        long ticks = time % 24000;
        int hours = (int) ((ticks / 1000 + 6) % 24);
        int minutes = (int) (ticks % 1000 * 60 / 1000);
        return Text.translatable("tech.blocktech.feed.clock", day, String.format("%02d:%02d", hours, minutes)).getString();
    }

    /** The record button in the top bar: a red dot, or a square while filming. Returns its x. */
    public static int recordButton(DrawContext ctx, TextRenderer font, int vx, int vy, int vw, int mouseX, int mouseY) {
        int x = vx + vw - 34;
        boolean hover = hoverRecord(vx, vy, vw, mouseX, mouseY);
        if (PhoneAppearance.modern()) {
            ModernUi.round(ctx, x - 2, vy + 2, 14, 10, 5, hover ? 0x80FFFFFF : 0x42FFFFFF);
            if (MineProRecorder.recording()) ctx.fill(x + 2, vy + 4, x + 8, vy + 10, 0xFFFFFFFF);
            else ModernUi.round(ctx, x + 2, vy + 4, 6, 6, 3, 0xFFFF4268);
            return x;
        }
        ctx.fill(x - 2, vy + 2, x + 12, vy + 12, hover ? 0x60FFFFFF : 0x30FFFFFF);
        if (MineProRecorder.recording()) {
            ctx.fill(x + 2, vy + 4, x + 8, vy + 10, 0xFFFFFFFF);
        } else {
            ctx.fill(x + 2, vy + 4, x + 8, vy + 10, 0xFFE03030);
            ctx.fill(x + 1, vy + 5, x + 9, vy + 9, 0xFFE03030);
        }
        return x;
    }

    public static boolean hoverRecord(int vx, int vy, int vw, double mouseX, double mouseY) {
        int x = vx + vw - 34;
        return mouseX >= x - 2 && mouseX < x + 12 && mouseY >= vy + 2 && mouseY < vy + 12;
    }

    /** "REC 0:42" under the LIVE sign while filming. */
    public static void recordingTime(DrawContext ctx, TextRenderer font, int vx, int vy) {
        if (MineProRecorder.recording()) {
            ctx.drawTextWithShadow(font, "REC " + MineProRecorder.clock(MineProRecorder.elapsedMs()), vx + 14, vy + 18, 0xFFFF6060);
        }
    }
}
