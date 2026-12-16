package io.github.efkrdnz.blockcasino.client;

import io.github.efkrdnz.blockcasino.game.Roulette;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;

/** A European roulette wheel seen from above, and its ball. */
public final class RouletteWheel {
    public static final float STEP = 360f / Roulette.POCKETS;
    public static final int RED = 0xFFB8232F;
    public static final int BLACK = 0xFF1C1C22;
    public static final int GREEN = 0xFF1F8048;
    private static final int GOLD = 0xFFE0B84E;
    private static final int GOLD_DARK = 0xFF9C7A2A;
    private static final int WOOD = 0xFF5A3418;
    private static final int WOOD_DARK = 0xFF3A200E;
    private static final int TRACK = 0xFF8C5A2C;

    private RouletteWheel() {
    }

    public static int color(int number) {
        return number == 0 ? GREEN : Roulette.red(number) ? RED : BLACK;
    }

    /**
     * Draws the wheel turned by {@code angle} degrees (clockwise), with the ball at
     * {@code ballAngle} and {@code ballRadius} (0 to 1 of the wheel's radius; below 0, no ball).
     */
    public static void draw(DrawContext ctx, TextRenderer font, float cx, float cy, float r, float angle,
                            float ballAngle, float ballRadius, int highlight) {
        Shapes.disc(ctx, cx, cy + 2, r + 1, 0x66000000);
        Shapes.disc(ctx, cx, cy, r, WOOD_DARK);
        Shapes.ring(ctx, cx, cy, r * 0.93f, r - 1, WOOD);
        Shapes.ring(ctx, cx, cy, r * 0.80f, r * 0.93f, TRACK);
        Shapes.ring(ctx, cx, cy, r * 0.80f, r * 0.82f, 0xFF6E4320);
        float inner = r * 0.56f;
        float outer = r * 0.80f;
        for (int i = 0; i < Roulette.POCKETS; i++) {
            int number = Roulette.WHEEL[i];
            float a = angle + i * STEP;
            int color = color(number);
            if (number == highlight) {
                color = Shapes.mix(color, 0xFFFFFFFF, 0.35f);
            }
            Shapes.arc(ctx, cx, cy, inner, outer, a - STEP / 2, a + STEP / 2, color);
            Shapes.arc(ctx, cx, cy, inner, outer, a - STEP / 2 - 0.6f, a - STEP / 2 + 0.6f, GOLD_DARK);
        }
        // Numbers, read from outside.
        if (r >= 40) {
            float scale = MathHelper.clamp(r / 140f, 0.35f, 0.75f);
            var m = ctx.getMatrices();
            for (int i = 0; i < Roulette.POCKETS; i++) {
                String text = Integer.toString(Roulette.WHEEL[i]);
                m.push();
                m.translate(cx, cy, 0);
                m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(angle + i * STEP));
                m.translate(0, -(r * 0.74f), 0);
                m.scale(scale, scale, 1);
                ctx.drawText(font, text, -font.getWidth(text) / 2, -4, 0xFFF4EEDD, false);
                m.pop();
            }
        }
        // Cone, its gold ring and the turret.
        Shapes.disc(ctx, cx, cy, inner, WOOD);
        Shapes.ring(ctx, cx, cy, inner - 1.5f, inner, GOLD);
        Shapes.disc(ctx, cx, cy, r * 0.40f, 0xFF6A3E1C);
        for (int i = 0; i < 8; i++) {
            Shapes.arc(ctx, cx, cy, r * 0.22f, r * 0.40f, angle + i * 45 - 2, angle + i * 45 + 2, 0x30000000);
        }
        Shapes.disc(ctx, cx, cy, r * 0.18f, GOLD_DARK);
        Shapes.disc(ctx, cx, cy, r * 0.14f, GOLD);
        for (int i = 0; i < 4; i++) {
            float a = (angle + i * 90) * MathHelper.RADIANS_PER_DEGREE;
            float sx = MathHelper.sin(a);
            float sy = -MathHelper.cos(a);
            float px = -sy;
            float py = sx;
            float w = Math.max(1, r * 0.025f);
            float l1 = r * 0.06f;
            float l2 = r * 0.30f;
            Shapes.quad(ctx, cx + sx * l1 + px * w, cy + sy * l1 + py * w, cx + sx * l2 + px * w, cy + sy * l2 + py * w,
                    cx + sx * l2 - px * w, cy + sy * l2 - py * w, cx + sx * l1 - px * w, cy + sy * l1 - py * w, GOLD);
            Shapes.disc(ctx, cx + sx * l2, cy + sy * l2, w * 1.6f, GOLD);
        }
        Shapes.disc(ctx, cx, cy, r * 0.06f, 0xFFF6DC8A);
        if (ballRadius > 0) {
            float a = ballAngle * MathHelper.RADIANS_PER_DEGREE;
            float bx = cx + MathHelper.sin(a) * r * ballRadius;
            float by = cy - MathHelper.cos(a) * r * ballRadius;
            float br = Math.max(2, r * 0.045f);
            Shapes.disc(ctx, bx + 0.6f, by + 0.8f, br, 0x66000000);
            Shapes.disc(ctx, bx, by, br, 0xFFB9B9C0);
            Shapes.disc(ctx, bx - br * 0.2f, by - br * 0.2f, br * 0.75f, 0xFFFFFFFF);
        }
    }
}
