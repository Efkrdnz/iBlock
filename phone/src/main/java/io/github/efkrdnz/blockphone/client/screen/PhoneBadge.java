package io.github.efkrdnz.blockphone.client.screen;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;

/** The red count badge drawn on the top-right corner of an app icon. */
public final class PhoneBadge {
    private PhoneBadge() {
    }

    /** Draws {@code count} with its top-right corner at ({@code right}, {@code top}). Does nothing for 0. */
    public static void draw(DrawContext ctx, TextRenderer font, int count, int right, int top) {
        if (count <= 0) {
            return;
        }
        String text = count > 99 ? "99+" : String.valueOf(count);
        int w = Math.max(9, font.getWidth(text) + 4);
        int left = right - w;
        ctx.fill(left, top + 1, right, top + 9, 0xFF000000);
        ctx.fill(left + 1, top, right - 1, top + 10, 0xFF000000);
        ctx.fill(left + 1, top + 1, right - 1, top + 9, 0xFFE03A3A);
        ctx.drawText(font, text, left + (w - font.getWidth(text)) / 2 + 1, top + 1, 0xFFFFFFFF, false);
    }
}
