package io.github.efkrdnz.blockphone.client.camera;

import com.mojang.blaze3d.systems.RenderSystem;
import io.github.efkrdnz.blockphone.client.screen.ModernIcons;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blockphone.client.screen.PixelButton;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

/** White coverage masks shared by the Sky camera and gallery. Rasterized once, tinted at draw time. */
public enum SkyMedia {
    DISC, RING, FLIP, FLASH, PHOTO, PLAY, PAUSE, LOCK;

    private static final int TILE = 96;
    private static final int WIDTH = 4 * TILE, HEIGHT = 2 * TILE;
    private static Identifier atlas;

    public static void arrow(DrawContext ctx, TextRenderer font, PixelButton button, boolean forward, int mx, int my) {
        button.draw(ctx, font, Text.empty(), 0xFF3A3A48, mx, my);
        int size = Math.min(button.height(), button.width()) - 2;
        var symbol = forward ? ModernIcons.Symbol.FORWARD : ModernIcons.Symbol.BACK;
        symbol.draw(ctx, button.x() + (button.width() - size) / 2, button.y() + 1, size, 0xFFFFFFFF);
    }

    public static void counter(DrawContext ctx, TextRenderer font, Text label, int right, int top) {
        int width = font.getWidth(label);
        pill(ctx, right - width - 12, top + 2, width + 9, 12, 0xA90B0F18);
        ctx.drawText(font, label, right - width - 7, top + 4, 0xFFFFFFFF, false);
    }

    public static void playMark(DrawContext ctx, int cx, int cy) {
        DISC.draw(ctx, cx - 12, cy - 12, 24, 0xA90B0F18);
        PLAY.draw(ctx, cx - 8, cy - 8, 16, 0xFFFFFFFF);
    }

    /** Quarter-pixel layout gives camera pills a true semicircle even at odd heights. */
    public static void pill(DrawContext ctx, int x, int y, int w, int h, int color) {
        if (w <= 0 || h <= 0) return;
        ctx.getMatrices().push();
        ctx.getMatrices().scale(0.25F, 0.25F, 1);
        ModernUi.round(ctx, x * 4, y * 4, w * 4, h * 4, Math.min(w, h) * 2, color);
        ctx.getMatrices().pop();
    }

    public void draw(DrawContext ctx, int x, int y, int size, int color) {
        ModernUi.finishLayer(ctx);
        float[] old = RenderSystem.getShaderColor();
        float r = old[0], g = old[1], b = old[2], a = old[3];
        RenderSystem.enableBlend();
        RenderSystem.setShaderColor(r * ((color >>> 16) & 255) / 255F, g * ((color >>> 8) & 255) / 255F,
                b * (color & 255) / 255F, a * (color >>> 24) / 255F);
        try {
            ctx.drawTexture(texture(), x, y, size, size, ordinal() % 4 * TILE, ordinal() / 4 * TILE,
                    TILE, TILE, WIDTH, HEIGHT);
        } finally {
            RenderSystem.setShaderColor(r, g, b, a);
            RenderSystem.disableBlend();
        }
    }

    private static Identifier texture() {
        if (atlas != null) return atlas;
        BufferedImage sheet = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = sheet.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setColor(Color.WHITE);
        for (SkyMedia symbol : values()) {
            Graphics2D tile = (Graphics2D) g.create(symbol.ordinal() % 4 * TILE, symbol.ordinal() / 4 * TILE, TILE, TILE);
            tile.setStroke(new BasicStroke(7, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            symbol.paint(tile);
            tile.dispose();
        }
        g.dispose();
        NativeImage image = new NativeImage(WIDTH, HEIGHT, false);
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                // Keep zero-alpha texels white too, avoiding dark halos around the line art.
                image.setColor(x, y, sheet.getRGB(x, y) | 0x00FFFFFF);
            }
        }
        NativeImageBackedTexture texture = new NativeImageBackedTexture(image) {
            @Override
            public void setFilter(boolean bilinear, boolean mipmap) {
                super.setFilter(true, false);
            }
        };
        atlas = MinecraftClient.getInstance().getTextureManager().registerDynamicTexture("iblock_sky_media", texture);
        texture.setFilter(true, false);
        return atlas;
    }

    private void paint(Graphics2D g) {
        switch (this) {
            case DISC -> g.fillOval(1, 1, 94, 94);
            case RING -> {
                g.setStroke(new BasicStroke(4.5F));
                g.drawOval(3, 3, 90, 90);
            }
            case FLIP -> {
                Path2D arrow = new Path2D.Float();
                arrow.moveTo(15, 41);
                arrow.curveTo(23, 17, 58, 12, 78, 35);
                arrow.moveTo(78, 15);
                arrow.lineTo(78, 35);
                arrow.lineTo(58, 35);
                g.draw(arrow);
                g.rotate(Math.PI, 48, 48);
                g.draw(arrow);
            }
            case FLASH -> g.fillPolygon(new int[]{51, 73, 53, 78, 29, 40, 18},
                    new int[]{5, 5, 39, 39, 91, 54, 54}, 7);
            case PHOTO -> {
                g.drawRoundRect(10, 16, 76, 64, 14, 14);
                g.fillOval(24, 27, 14, 14);
                g.drawPolyline(new int[]{15, 34, 46, 63, 82}, new int[]{68, 51, 60, 43, 62}, 5);
            }
            case PLAY -> {
                int[] x = {26, 79, 26}, y = {15, 48, 81};
                g.fillPolygon(x, y, 3);
                g.drawPolygon(x, y, 3);
            }
            case PAUSE -> {
                g.fillRoundRect(21, 13, 19, 70, 8, 8);
                g.fillRoundRect(56, 13, 19, 70, 8, 8);
            }
            case LOCK -> {
                g.setStroke(new BasicStroke(10));
                g.drawRoundRect(26, 9, 44, 56, 44, 44);
                g.fillRoundRect(11, 39, 74, 52, 12, 12);
                g.setComposite(java.awt.AlphaComposite.Clear);
                g.fillRoundRect(42, 56, 12, 20, 12, 12);
            }
        }
    }
}
