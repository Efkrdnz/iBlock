package io.github.efkrdnz.blockcasino.client;

import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.util.math.MathHelper;
import org.joml.Matrix4f;

/**
 * Flat shapes for the casino's drawings: any four-sided shape, discs, rings and parts of them,
 * and pixel-art patterns. Drawn on the same layer as {@link DrawContext#fill}.
 */
public final class Shapes {
    private Shapes() {
    }

    /** A filled quadrilateral through four corners, in order around it. */
    public static void quad(DrawContext ctx, float x1, float y1, float x2, float y2, float x3, float y3, float x4, float y4, int color) {
        // Same turning direction as DrawContext.fill, so back-face culling keeps it.
        float area = (x1 * y2 - x2 * y1) + (x2 * y3 - x3 * y2) + (x3 * y4 - x4 * y3) + (x4 * y1 - x1 * y4);
        Matrix4f m = ctx.getMatrices().peek().getPositionMatrix();
        VertexConsumer vc = ctx.getVertexConsumers().getBuffer(RenderLayer.getGui());
        if (area <= 0) {
            vc.vertex(m, x1, y1, 0).color(color);
            vc.vertex(m, x2, y2, 0).color(color);
            vc.vertex(m, x3, y3, 0).color(color);
            vc.vertex(m, x4, y4, 0).color(color);
        } else {
            vc.vertex(m, x4, y4, 0).color(color);
            vc.vertex(m, x3, y3, 0).color(color);
            vc.vertex(m, x2, y2, 0).color(color);
            vc.vertex(m, x1, y1, 0).color(color);
        }
    }

    private static int segments(float r) {
        return MathHelper.clamp((int) (r * 1.2f), 12, 96);
    }

    public static void disc(DrawContext ctx, float cx, float cy, float r, int color) {
        ellipse(ctx, cx, cy, r, r, 0, 360, color);
    }

    /**
     * A filled ellipse, or a slice of one from angle {@code from} to {@code to} in degrees,
     * clockwise from the right (90 is straight down).
     */
    public static void ellipse(DrawContext ctx, float cx, float cy, float rx, float ry, float from, float to, int color) {
        int n = Math.max(2, (int) Math.ceil(segments(Math.max(rx, ry)) * (to - from) / 360f));
        float step = (to - from) / n;
        for (int i = 0; i < n; i++) {
            float a1 = (from + i * step) * MathHelper.RADIANS_PER_DEGREE;
            float a2 = (from + (i + 1) * step) * MathHelper.RADIANS_PER_DEGREE;
            float x1 = cx + rx * MathHelper.cos(a1);
            float y1 = cy + ry * MathHelper.sin(a1);
            float x2 = cx + rx * MathHelper.cos(a2);
            float y2 = cy + ry * MathHelper.sin(a2);
            quad(ctx, cx, cy, x1, y1, x2, y2, x2, y2, color);
        }
    }

    /** A ring between radii {@code r1} and {@code r2}. */
    public static void ring(DrawContext ctx, float cx, float cy, float r1, float r2, int color) {
        arc(ctx, cx, cy, r1, r2, 0, 360, color);
    }

    /** Part of a ring, from angle {@code from} to {@code to} in degrees clockwise from straight up. */
    public static void arc(DrawContext ctx, float cx, float cy, float r1, float r2, float from, float to, int color) {
        int n = Math.max(1, (int) Math.ceil(segments(r2) * (to - from) / 360f));
        float step = (to - from) / n;
        for (int i = 0; i < n; i++) {
            float a1 = (from + i * step) * MathHelper.RADIANS_PER_DEGREE;
            float a2 = (from + (i + 1) * step) * MathHelper.RADIANS_PER_DEGREE;
            float s1 = MathHelper.sin(a1);
            float c1 = -MathHelper.cos(a1);
            float s2 = MathHelper.sin(a2);
            float c2 = -MathHelper.cos(a2);
            quad(ctx, cx + s1 * r1, cy + c1 * r1, cx + s1 * r2, cy + c1 * r2, cx + s2 * r2, cy + c2 * r2, cx + s2 * r1, cy + c2 * r1, color);
        }
    }

    /** A ring around an ellipse, {@code width} thick, from angle {@code from} to {@code to} (as {@link #ellipse}). */
    public static void ellipseRing(DrawContext ctx, float cx, float cy, float rx, float ry, float width, float from, float to, int color) {
        int n = Math.max(2, (int) Math.ceil(segments(Math.max(rx, ry)) * (to - from) / 360f));
        float step = (to - from) / n;
        for (int i = 0; i < n; i++) {
            float a1 = (from + i * step) * MathHelper.RADIANS_PER_DEGREE;
            float a2 = (from + (i + 1) * step) * MathHelper.RADIANS_PER_DEGREE;
            float c1 = MathHelper.cos(a1);
            float s1 = MathHelper.sin(a1);
            float c2 = MathHelper.cos(a2);
            float s2 = MathHelper.sin(a2);
            quad(ctx, cx + rx * c1, cy + ry * s1, cx + (rx - width) * c1, cy + (ry - width) * s1,
                    cx + (rx - width) * c2, cy + (ry - width) * s2, cx + rx * c2, cy + ry * s2, color);
        }
    }

    /** A pixel-art picture: 'o' is drawn in {@code color}, anything else is left out. */
    public static void pattern(DrawContext ctx, String[] rows, int x, int y, int scale, int color) {
        for (int j = 0; j < rows.length; j++) {
            String row = rows[j];
            int i = 0;
            while (i < row.length()) {
                if (row.charAt(i) != 'o') {
                    i++;
                    continue;
                }
                int start = i;
                while (i < row.length() && row.charAt(i) == 'o') {
                    i++;
                }
                ctx.fill(x + start * scale, y + j * scale, x + i * scale, y + (j + 1) * scale, color);
            }
        }
    }

    /** A rectangle with its corner pixels cut, for a rounded pixel look. */
    public static void rounded(DrawContext ctx, int x1, int y1, int x2, int y2, int color) {
        if (PhoneAppearance.modern()) {
            int sky = switch (color & 0xFFFFFF) {
                case 0x140A0C, 0x101014, 0x0B0B10 -> 0x192D4B;
                case 0x281408 -> 0x174A64;
                case 0x5A3A1A, 0x6A5A4A -> 0x456080;
                case 0x0F3E22 -> 0x103954;
                default -> color & 0xFFFFFF;
            };
            ModernUi.round(ctx, x1, y1, x2 - x1, y2 - y1, 5, (color & 0xFF000000) | sky);
            return;
        }
        ctx.fill(x1 + 1, y1, x2 - 1, y2, color);
        ctx.fill(x1, y1 + 1, x1 + 1, y2 - 1, color);
        ctx.fill(x2 - 1, y1 + 1, x2, y2 - 1, color);
    }

    public static int mix(int a, int b, float t) {
        t = MathHelper.clamp(t, 0, 1);
        int aa = a >>> 24, ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int ba = b >>> 24, br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        return ((int) (aa + (ba - aa) * t) << 24) | ((int) (ar + (br - ar) * t) << 16)
                | ((int) (ag + (bg - ag) * t) << 8) | (int) (ab + (bb - ab) * t);
    }
}
