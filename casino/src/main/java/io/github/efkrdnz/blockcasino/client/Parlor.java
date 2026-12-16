package io.github.efkrdnz.blockcasino.client;

import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

/** The casino's surroundings: patterned walls and a neon sign. */
final class Parlor {
    private Parlor() {
    }

    /** A dark red wall with a diamond wallpaper and a gold trim along the bottom. */
    static void wall(DrawContext ctx, int x, int y, int width, int height) {
        if (PhoneAppearance.modern()) {
            ctx.fillGradient(x, y, x + width, y + height, 0xFF253460, 0xFF0B112A);
            for (int i = 0; i < 4; i++) {
                float k = 1 - i * 0.18f;
                Shapes.ellipse(ctx, x + width * 0.23f, y, width * 0.45f * k, height * 0.86f * k, 0, 180, 0x0B31CACC);
                Shapes.ellipse(ctx, x + width * 0.85f, y, width * 0.47f * k, height * 0.98f * k, 0, 180, 0x0BA673E5);
            }
            return;
        }
        ctx.fillGradient(x, y, x + width, y + height, 0xFF3A1019, 0xFF16060A);
        for (int j = 0; j < height; j += 16) {
            for (int i = (j / 16) % 2 * 16; i < width; i += 32) {
                int px = x + i + 16;
                int py = y + j + 8;
                ctx.fill(px - 1, py - 3, px + 1, py + 3, 0x14FFD08A);
                ctx.fill(px - 3, py - 1, px + 3, py + 1, 0x14FFD08A);
            }
        }
        // A soft pool of light from a lamp above the middle of the room.
        for (int i = 0; i < 6; i++) {
            float k = 1 - i * 0.14f;
            Shapes.ellipse(ctx, x + width / 2f, y, width * 0.34f * k, height * 0.8f * k, 0, 180, 0x0AFFE2B0);
        }
    }

    /** Text with a soft glow, like a neon sign. */
    static void neon(DrawContext ctx, TextRenderer font, Text text, int cx, int y, float scale) {
        var m = ctx.getMatrices();
        int w = font.getWidth(text);
        m.push();
        m.translate(cx, y, 0);
        m.scale(scale, scale, 1);
        if (PhoneAppearance.modern()) {
            ctx.drawText(font, text, -w / 2, 1, 0xFF243B65, false);
            ctx.drawText(font, text, -w / 2, 0, 0xFFE3F7FF, false);
            m.pop();
            return;
        }
        int[][] offsets = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};
        for (int[] o : offsets) {
            ctx.drawText(font, text, -w / 2 + o[0], o[1], 0x55FF6A8A, false);
        }
        ctx.drawText(font, text, -w / 2, 0, 0xFFFFE3EC, false);
        m.pop();
    }

    /** The shared semicircular rail and baize beneath the cards. */
    static void table(DrawContext ctx, int cx, int top, int rx, int ry) {
        boolean sky = PhoneAppearance.modern();
        ctx.fill(cx - rx - 8, top - 5, cx + rx + 8, top + 1, sky ? 0xFF233E62 : 0xFF3B1F0D);
        ctx.fill(cx - rx - 8, top - 5, cx + rx + 8, top - 4, sky ? 0xFF75C4DB : 0xFF7A4A24);
        Shapes.ellipse(ctx, cx, top, rx + 8, ry + 8, 0, 180, sky ? 0xFF203455 : 0xFF4A2814);
        Shapes.ellipseRing(ctx, cx, top, rx + 8, ry + 8, 2, 0, 180, sky ? 0xFF58769A : 0xFF6E3F1F);
        Shapes.ellipse(ctx, cx, top, rx, ry, 0, 180, sky ? 0xFF115264 : 0xFF1C6A3B);
        Shapes.ellipseRing(ctx, cx, top, rx, ry, 9, 0, 180, 0x26000000);
        if (sky) Shapes.ellipseRing(ctx, cx, top, rx - 2, ry - 2, 1, 0, 180, 0xFF45B5BD);
        ctx.fill(cx - rx, top, cx + rx, top + 2, 0x30000000);
    }
}
