package io.github.efkrdnz.blockphone.client.games;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import net.minecraft.util.math.MathHelper;

/**
 * Stack: a slab slides back and forth; drop it (Space or a click) onto the tower. What hangs
 * over the edge falls off, so the slabs get narrower. Land one exactly for a "Perfect", which
 * keeps it whole.
 */
class StackGame extends ArcadeScreen {
    private static final double W = 100;
    private static final double SLAB_H = 6;
    private static final double START_W = 56;
    /** Within this much of the slab below counts as exactly on top. */
    private static final double PERFECT = 1.6;

    private record Slab(double x, double w, int color) {
    }

    /** A piece cut off and falling. */
    private static final class Falling {
        double x;
        double y;
        final double w;
        final int color;
        double vy;

        Falling(double x, double y, double w, int color) {
            this.x = x;
            this.y = y;
            this.w = w;
            this.color = color;
        }
    }

    private final List<Slab> tower = new ArrayList<>();
    private final List<Falling> falling = new ArrayList<>();
    private double moverX;
    private double moverW;
    private double moverV;
    /** How far the view has scrolled up, smoothly following the top of the tower. */
    private double camera;
    private long perfectAt = -1;
    private int streak;

    StackGame(Screen parent) {
        super("stack", parent, 0xFF4A6FD0);
    }

    @Override
    void reset() {
        tower.clear();
        falling.clear();
        tower.add(new Slab((W - START_W) / 2, START_W, color(0)));
        moverW = START_W;
        moverX = 0;
        moverV = 45;
        camera = 0;
        streak = 0;
        perfectAt = -1;
    }

    /** Colours slowly go round the rainbow as the tower grows. */
    private static int color(int level) {
        float hue = (level * 0.035F + 0.55F) % 1F;
        int rgb = MathHelper.hsvToRgb(hue, 0.55F, 0.95F);
        return 0xFF000000 | rgb;
    }

    @Override
    void action() {
        Slab top = tower.get(tower.size() - 1);
        double left = Math.max(moverX, top.x());
        double right = Math.min(moverX + moverW, top.x() + top.w());
        int level = tower.size();
        double y = level * SLAB_H;
        if (right - left <= 0) {
            falling.add(new Falling(moverX, y, moverW, color(level)));
            gameOver();
            return;
        }
        if (Math.abs(moverX - top.x()) <= PERFECT) {
            // Exactly on top: keep it whole.
            tower.add(new Slab(top.x(), moverW, color(level)));
            streak++;
            perfectAt = Util.getMeasuringTimeMs();
            sound(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 0.8F + Math.min(streak, 8) * 0.1F);
        } else {
            streak = 0;
            if (moverX < left) {
                falling.add(new Falling(moverX, y, left - moverX, color(level)));
            }
            if (moverX + moverW > right) {
                falling.add(new Falling(right, y, moverX + moverW - right, color(level)));
            }
            tower.add(new Slab(left, right - left, color(level)));
            moverW = right - left;
            sound(SoundEvents.BLOCK_WOOD_PLACE, 1.0F);
        }
        score = tower.size() - 1;
        // The next slab comes from the side, a little faster.
        moverV = Math.copySign(Math.min(110, 45 + score * 2.2), tower.size() % 2 == 0 ? -1 : 1);
        moverX = moverV > 0 ? -moverW : W;
    }

    @Override
    void step() {
        moverX += moverV * STEP;
        if (moverX + moverW > W + 20 && moverV > 0 || moverX < -20 && moverV < 0) {
            moverV = -moverV;
        }
        for (Falling f : falling) {
            f.vy += 160 * STEP;
            f.y -= f.vy * STEP;
        }
        falling.removeIf(f -> f.y < camera - 200);
        double target = Math.max(0, tower.size() * SLAB_H - viewHeight() * 0.55);
        camera += (target - camera) * 0.12;
    }

    private double scale() {
        return fieldW / W;
    }

    private double viewHeight() {
        return fieldH / scale();
    }

    @Override
    void draw(DrawContext ctx, int mouseX, int mouseY) {
        // Sky getting darker the higher the tower goes.
        float t = (float) MathHelper.clamp(camera / 400, 0, 1);
        int sky = lerpColor(0xFF8EC8F0, 0xFF101830, t);
        ctx.fill(fieldX, fieldY, fieldX + fieldW, fieldY + fieldH, sky);
        double s = scale();
        for (int i = 0; i < tower.size(); i++) {
            Slab slab = tower.get(i);
            slab(ctx, slab.x(), i * SLAB_H, slab.w(), slab.color(), s);
        }
        if (state == State.PLAYING || state == State.PAUSED) {
            slab(ctx, moverX, tower.size() * SLAB_H, moverW, color(tower.size()), s);
        }
        for (Falling f : falling) {
            slab(ctx, f.x, f.y, f.w, f.color, s);
        }
        if (perfectAt >= 0 && Util.getMeasuringTimeMs() - perfectAt < 700) {
            Text perfect = Text.translatable(streak > 1 ? "games.blockphone.stack.perfect_streak" : "games.blockphone.stack.perfect", streak);
            int y = screenY(tower.size() * SLAB_H, s) - 14;
            ctx.drawText(textRenderer, perfect, fieldX + (fieldW - textRenderer.getWidth(perfect)) / 2, y, 0xFFFFFFFF, true);
        }
    }

    private int screenY(double y, double s) {
        return fieldY + fieldH - (int) Math.round((y - camera) * s);
    }

    private void slab(DrawContext ctx, double x, double y, double w, int color, double s) {
        int x0 = fieldX + (int) Math.round(x * s);
        int x1 = fieldX + (int) Math.round((x + w) * s);
        int y1 = screenY(y, s);
        int y0 = screenY(y + SLAB_H, s);
        ctx.fill(x0, y0, x1, y1, color);
        ctx.fill(x0, y0, x1, y0 + 1, 0x50FFFFFF);
        ctx.fill(x0, y1 - 1, x1, y1, 0x40000000);
    }

    private static int lerpColor(int a, int b, float t) {
        int r = (int) MathHelper.lerp(t, (a >> 16) & 0xFF, (b >> 16) & 0xFF);
        int g = (int) MathHelper.lerp(t, (a >> 8) & 0xFF, (b >> 8) & 0xFF);
        int bl = (int) MathHelper.lerp(t, a & 0xFF, b & 0xFF);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }
}
