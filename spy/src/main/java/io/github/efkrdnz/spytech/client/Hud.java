package io.github.efkrdnz.spytech.client;

import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import com.mojang.blaze3d.systems.RenderSystem;
import io.github.efkrdnz.spytech.SpyTech;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;

/**
 * The pieces GhostNet's screens are drawn from: rounded panels, keycaps, round markers with
 * an icon, a progress ring and soft vignettes. Sprites live in textures/gui/sprites/hud.
 */
public final class Hud {
    public static final int TEXT = 0xFFF2F4F6;
    public static final int MUTED = 0xFFA4ACB4;
    public static final int DIM = 0xFF6E767E;
    /** Things you control: bugged phones, hijacked cameras. */
    public static final int OWNED = 0xFF8FE0B0;
    public static final int WARN = 0xFFF0B85A;
    public static final int DANGER = 0xFFF0686A;
    public static final int KEY_TEXT = 0xFF22282E;

    private static final Identifier PANEL = sprite("panel");
    private static final Identifier KEY = sprite("key");
    private static final Identifier BADGE = sprite("badge");
    private static final Identifier BADGE_SELECTED = sprite("badge_selected");
    public static final Identifier VIGNETTE_DARK = SpyTech.id("textures/gui/hud/vignette_dark.png");
    public static final Identifier VIGNETTE_GLOW = SpyTech.id("textures/gui/hud/vignette_glow.png");
    private static final int RING_FRAMES = 24;

    private Hud() {
    }

    private static Identifier sprite(String path) {
        return SpyTech.id("hud/" + path);
    }

    /** Draws a sprite tinted with an ARGB colour. Flushes text and fills first so layers stay in order. */
    private static void tinted(DrawContext ctx, Identifier sprite, int x, int y, int w, int h, int argb) {
        ctx.draw();
        RenderSystem.enableBlend();
        RenderSystem.setShaderColor(((argb >> 16) & 255) / 255f, ((argb >> 8) & 255) / 255f, (argb & 255) / 255f,
                ((argb >>> 24) & 255) / 255f);
        ctx.drawGuiTexture(sprite, x, y, w, h);
        RenderSystem.setShaderColor(1, 1, 1, 1);
    }

    public static void panel(DrawContext ctx, int x, int y, int w, int h) {
        panel(ctx, x, y, w, h, 1.0f);
    }

    public static void panel(DrawContext ctx, int x, int y, int w, int h, float alpha) {
        if (PhoneAppearance.modern()) {
            ModernUi.round(ctx, x, y, w, h, 7, alpha(0xF211243A, alpha));
            ModernUi.stroke(ctx, x, y, w, h, 7, alpha(0xFF325378, alpha));
        } else {
            tinted(ctx, PANEL, x, y, w, h, alpha(0xFFFFFFFF, alpha));
        }
    }

    /** A 9×9 icon (with its shadow, 10×10) in this colour. */
    public static void icon(DrawContext ctx, String name, int x, int y, int argb) {
        tinted(ctx, sprite("icon/" + name), x, y, 10, 10, argb);
    }

    /** A keycap with a label on it. Returns its width. */
    public static int key(DrawContext ctx, TextRenderer font, String label, int x, int y) {
        int w = Math.max(11, font.getWidth(label) + 6);
        boolean dark = PhoneAppearance.modern() && ModernUi.dark();
        if (PhoneAppearance.modern()) ModernUi.round(ctx, x, y, w, 12, 4, dark ? 0xFF294A67 : 0xFFCAEAFF);
        else tinted(ctx, KEY, x, y, w, 12, 0xFFFFFFFF);
        ctx.drawText(font, label, x + (w - font.getWidth(label) + 1) / 2, y + 2, dark ? ModernUi.colors().ink() : KEY_TEXT, false);
        return w;
    }

    /** A keycap followed by what it does. Returns the total width. */
    public static int keyHint(DrawContext ctx, TextRenderer font, String key, Text what, int x, int y, int color) {
        int w = key(ctx, font, key, x, y);
        ctx.drawText(font, what, x + w + 4, y + 2, color, false);
        return w + 4 + font.getWidth(what);
    }

    public static int keyHintWidth(TextRenderer font, String key, Text what) {
        return Math.max(11, font.getWidth(key) + 6) + 4 + font.getWidth(what);
    }

    /** A round marker centred on (cx, cy) with an icon in it. */
    public static void marker(DrawContext ctx, String icon, int cx, int cy, int color, boolean selected, float alpha) {
        if (selected) {
            tinted(ctx, BADGE_SELECTED, cx - 7, cy - 7, 15, 15, alpha(0xFFFFFFFF, alpha));
            icon(ctx, icon, cx - 4, cy - 4, alpha(0xFF1A1F24, alpha));
        } else {
            tinted(ctx, BADGE, cx - 7, cy - 7, 15, 15, alpha(0xFFFFFFFF, alpha));
            icon(ctx, icon, cx - 4, cy - 4, alpha(color, alpha));
        }
    }

    /** A ring around a marker, filled clockwise to {@code progress} (0 to 1). */
    public static void ring(DrawContext ctx, int cx, int cy, float progress, int color) {
        int frame = MathHelper.clamp(Math.round(progress * RING_FRAMES), 0, RING_FRAMES);
        tinted(ctx, sprite("ring/" + frame), cx - 10, cy - 10, 21, 21, color);
    }

    /** A thin bar, filled to {@code progress}. */
    /** A raised button: style is "button", "button_fire" or "button_off". */
    public static void button(DrawContext ctx, TextRenderer font, Text label, int x, int y, int w, int h, String style, boolean hover) {
        String sprite = hover && !style.equals("button_off") ? style + "_hover" : style;
        if (PhoneAppearance.modern()) {
            int bg = switch (style) {
                case "button_off" -> 0xFF18263A;
                case "button_fire" -> hover ? 0xFFC53C59 : 0xFFA42C51;
                default -> hover ? 0xFF235D8D : 0xFF22496A;
            };
            ModernUi.round(ctx, x, y, w, h, 5, bg);
        } else {
            tinted(ctx, sprite(sprite), x, y, w, h, 0xFFFFFFFF);
        }
        int color = style.equals("button_off") ? DIM : TEXT;
        ctx.drawText(font, label, x + (w - font.getWidth(label) + 1) / 2, y + (h - 10) / 2, color, style.equals("button_fire"));
    }

    public static void bar(DrawContext ctx, int x, int y, int w, float progress, int color) {
        ctx.fill(x, y, x + w, y + 2, 0x3CFFFFFF);
        int filled = Math.round(w * MathHelper.clamp(progress, 0, 1));
        if (filled > 0) {
            ctx.fill(x, y, x + filled, y + 2, color);
        }
    }

    /** A full-screen vignette, tinted. */
    public static void vignette(DrawContext ctx, Identifier texture, int w, int h, int argb) {
        ctx.draw();
        RenderSystem.enableBlend();
        RenderSystem.setShaderColor(((argb >> 16) & 255) / 255f, ((argb >> 8) & 255) / 255f, (argb & 255) / 255f,
                ((argb >>> 24) & 255) / 255f);
        ctx.drawTexture(texture, 0, 0, w, h, 0, 0, 128, 128, 128, 128);
        RenderSystem.setShaderColor(1, 1, 1, 1);
    }

    public static int alpha(int argb, float alpha) {
        int a = Math.round(((argb >>> 24) & 255) * MathHelper.clamp(alpha, 0, 1));
        return (a << 24) | (argb & 0x00FFFFFF);
    }

    /**
     * A small card: an icon, a title and a second line, fading out at the end. Used for
     * "Bug planted", "Out of range" and the like. Centred on x.
     */
    public static void toast(DrawContext ctx, TextRenderer font, int x, int y, String icon, int iconColor,
                             Text title, Text detail, float alpha) {
        if (alpha <= 0.02f) {
            return;
        }
        int textW = Math.max(font.getWidth(title), detail == null ? 0 : font.getWidth(detail));
        int w = 10 + 10 + 6 + textW + 10;
        int h = detail == null ? 22 : 31;
        int left = x - w / 2;
        panel(ctx, left, y, w, h, alpha);
        icon(ctx, icon, left + 8, y + (h - 10) / 2, alpha(iconColor, alpha));
        ctx.drawText(font, title, left + 24, y + 7, alpha(TEXT, alpha), false);
        if (detail != null) {
            ctx.drawText(font, detail, left + 24, y + 18, alpha(MUTED, alpha), false);
        }
    }
}
