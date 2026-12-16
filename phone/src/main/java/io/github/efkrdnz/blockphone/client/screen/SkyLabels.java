package io.github.efkrdnz.blockphone.client.screen;

import com.mojang.blaze3d.systems.RenderSystem;
import io.github.efkrdnz.blockphone.client.api.PhoneApp;
import io.github.efkrdnz.blockphone.client.wallpaper.Wallpapers;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.List;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

/** Rasterize launch titles at physical pixel size. One bounded sheet, one draw per row. */
final class SkyLabels {
    private static final int COLUMNS = 4, HEIGHT = 8;
    private static final String[] names = new String[16];
    private static final boolean[] fallback = new boolean[names.length];
    private static final Font FACE = loadFace();
    private static NativeImageBackedTexture texture;
    private static Identifier id;
    private static int width, scale;

    private SkyLabels() {}

    private static Font loadFace() {
        try (var stream = SkyLabels.class.getResourceAsStream("/assets/blockphone/font/lato_semibold.ttf")) {
            return stream == null ? null : Font.createFont(Font.TRUETYPE_FONT, stream);
        } catch (FontFormatException | IOException ex) {
            return null; // Resource packs or languages without a matching glyph still have the game renderer.
        }
    }

    static void draw(DrawContext ctx, TextRenderer font, List<PhoneApp> apps, int first, int end,
                     int hidden, int x, int y, int w, int stride, int top, int bottom) {
        if (end <= first || w <= 0) return;
        int pixels = Math.clamp((int) Math.round(MinecraftClient.getInstance().getWindow().getScaleFactor()), 2, 6);
        boolean dirty = width != w || scale != pixels;
        for (int i = 0; i < names.length; ++i) {
            String name = i + first < end && i + first != hidden ? apps.get(i + first).name().getString() : "";
            if (!name.equals(names[i])) {
                names[i] = name;
                dirty = true;
            }
        }
        if (dirty) update(w, pixels);
        ModernUi.finishLayer(ctx);
        RenderSystem.enableBlend();
        var wallpaper = Wallpapers.current();
        float[] tint = RenderSystem.getShaderColor();
        float red = tint[0], green = tint[1], blue = tint[2], alpha = tint[3];
        try {
            for (int row = 0; row * COLUMNS < end - first; row++) {
                int ink = wallpaper.foreground((y + row * stride + 4F - top) / (bottom - top));
                if (ink != -1) RenderSystem.setShaderColor(red * (ink >> 16 & 255) / 255F,
                        green * (ink >> 8 & 255) / 255F, blue * (ink & 255) / 255F, alpha);
                ctx.drawTexture(id, x, y + row * stride, w, HEIGHT, 0, row * HEIGHT * scale,
                        w * scale, HEIGHT * scale, w * scale, HEIGHT * scale * 4);
                if (ink != -1) RenderSystem.setShaderColor(red, green, blue, alpha);
            }
        } finally {
            RenderSystem.setShaderColor(red, green, blue, alpha);
            RenderSystem.disableBlend();
        }
        for (int i = 0; i < end - first; i++) {
            if (!fallback[i]) continue;
            int cx = (2 * (i % COLUMNS) + 1) * w / (2 * COLUMNS);
            ctx.getMatrices().push();
            ctx.getMatrices().translate(x + cx, y + (i / COLUMNS) * stride + 1, 0);
            ctx.getMatrices().scale(0.6F, 0.6F, 1);
            PhoneText.drawCenteredFitted(ctx, font, Text.literal(names[i]), 0, 0,
                    Math.max(1, (int) ((w / COLUMNS - 3) / 0.6F)), wallpaper.foreground((y + i / COLUMNS * stride + 4F - top) / (bottom - top)), false);
            ctx.getMatrices().pop();
        }
    }

    private static void update(int w, int pixels) {
        var manager = MinecraftClient.getInstance().getTextureManager();
        int px = w * pixels, py = HEIGHT * pixels * 4;
        if (width != w || scale != pixels) {
            if (id != null) manager.destroyTexture(id);
            width = w;
            scale = pixels;
            texture = new NativeImageBackedTexture(new NativeImage(px, py, false));
            id = manager.registerDynamicTexture("iblock_titles", texture);
        }
        var sheet = new BufferedImage(px, py, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = sheet.createGraphics();
        try {
            if (FACE != null) g.setFont(FACE.deriveFont(5.6F * pixels));
            g.setColor(Color.WHITE);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            for (int i = 0; i < names.length; i++) {
                String label = names[i];
                fallback[i] = FACE == null || FACE.canDisplayUpTo(label) >= 0;
                if (fallback[i] || label.isEmpty()) continue;
                int cx = ((2 * (i % COLUMNS) + 1) * w / (2 * COLUMNS)) * pixels;
                double baseline = ((i / COLUMNS) * HEIGHT + 5.65) * pixels;
                double advance = g.getFont().getStringBounds(label, g.getFontRenderContext()).getWidth();
                if (advance <= 0) continue;
                double fit = Math.min(1, Math.max(1, (w / COLUMNS - 3) * pixels) / advance);
                if (fit < 0.78) {
                    fallback[i] = true;
                    continue;
                }
                var transform = g.getTransform();
                g.translate(cx, Math.round(baseline));
                g.scale(fit, 1);
                g.drawString(label, (float) (-advance / 2), 0);
                g.setTransform(transform);
            }
        } finally {
            g.dispose();
        }
        NativeImage image = texture.getImage();
        for (int row = 0; row < py; row++) {
            for (int col = 0; col < px; col++) {
                image.setColor(col, row, sheet.getRGB(col, row) | 0x00FFFFFF);
            }
        }
        texture.upload();
        texture.setFilter(true, false);
    }
}
