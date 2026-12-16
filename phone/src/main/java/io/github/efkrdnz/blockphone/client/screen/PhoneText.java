package io.github.efkrdnz.blockphone.client.screen;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

public final class PhoneText {
    private PhoneText() {
    }

    /** Keeps a short label at its normal size, marking any omitted text. */
    public static String fit(TextRenderer font, String text, int maxWidth) {
        if (maxWidth <= 0) {
            return "";
        }
        if (font.getWidth(text) <= maxWidth) {
            return text;
        }
        String dots = "...";
        int room = maxWidth - font.getWidth(dots);
        if (room <= 0) {
            return font.trimToWidth(text, maxWidth);
        }
        return font.trimToWidth(text, room).stripTrailing() + dots;
    }

    /**
     * Draws text centred on {@code centerX}. Text wider than {@code maxWidth} is scaled
     * down to fit instead of being cut off.
     */
    public static void drawCenteredFitted(DrawContext ctx, TextRenderer font, Text text, int centerX, int y,
                                          int maxWidth, int color, boolean shadow) {
        int width = font.getWidth(text);
        if (width <= maxWidth) {
            ctx.drawText(font, text, centerX - width / 2, y, color, shadow);
            return;
        }
        float scale = maxWidth / (float) width;
        ctx.getMatrices().push();
        ctx.getMatrices().translate(centerX - maxWidth / 2.0F, y + (font.fontHeight * (1 - scale)) / 2.0F, 0);
        ctx.getMatrices().scale(scale, scale, 1);
        ctx.drawText(font, text, 0, 0, color, shadow);
        ctx.getMatrices().pop();
    }
}
