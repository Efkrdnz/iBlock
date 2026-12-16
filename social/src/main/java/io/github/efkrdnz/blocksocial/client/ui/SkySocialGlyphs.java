package io.github.efkrdnz.blocksocial.client.ui;

import com.mojang.blaze3d.systems.RenderSystem;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.util.Map;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;
import org.joml.Matrix4f;

/** Original control artwork, independent of app icons. White coverage masks take their tint at draw time. */
public enum SkySocialGlyphs {
    HEART, OUTLINE, SHARE, BUBBLE, INFO, TRASH, PLUS, PERSON, PENCIL, GEAR,
    HOME, PHONE, VIDEO, PIN, LOCK, CHECK, MICROPHONE, FLIP, SLASH, END, SPEAKER, MINIMIZE,
    BACK, NEXT, SEND, COMPOSE, TAIL_LEFT, TAIL_RIGHT;

    private static final int CELL = 48, WIDTH = CELL * 5, HEIGHT = CELL * ((values().length + 4) / 5);
    private static Identifier texture;
    private static final Map<String[], SkySocialGlyphs> PATTERNS = Map.ofEntries(
            Map.entry(SocialIcons.HEART, HEART), Map.entry(SocialIcons.HEART_EMPTY, OUTLINE),
            Map.entry(SocialIcons.SHARE, SHARE), Map.entry(SocialIcons.BUBBLE, BUBBLE),
            Map.entry(SocialIcons.INFO, INFO), Map.entry(SocialIcons.TRASH, TRASH),
            Map.entry(SocialIcons.PLUS, PLUS), Map.entry(SocialIcons.PERSON, PERSON),
            Map.entry(SocialIcons.PENCIL, PENCIL), Map.entry(SocialIcons.GEAR, GEAR),
            Map.entry(SocialIcons.HOME, HOME), Map.entry(SocialIcons.PHONE, PHONE),
            Map.entry(SocialIcons.VIDEO, VIDEO), Map.entry(SocialIcons.PIN, PIN), Map.entry(SocialIcons.LOCK, LOCK));

    static boolean pattern(DrawContext ctx, String[] icon, int x, int y, int outline, int fill) {
        SkySocialGlyphs glyph = PATTERNS.get(icon);
        if (glyph == null) return false;
        glyph.draw(ctx, x, y, icon.length, glyph == HEART && fill != 0 ? fill : outline, false);
        return true;
    }

    public void draw(DrawContext ctx, int x, int y, int size, int color) {
        draw(ctx, x, y, size, color, false);
    }

    void draw(DrawContext ctx, int x, int y, int size, int color, boolean crossed) {
        ModernUi.finishLayer(ctx);
        RenderSystem.setShaderTexture(0, atlas());
        RenderSystem.setShader(GameRenderer::getPositionTexColorProgram);
        RenderSystem.enableBlend();
        Matrix4f matrix = ctx.getMatrices().peek().getPositionMatrix();
        BufferBuilder batch = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_TEXTURE_COLOR);
        quad(batch, matrix, x, y, size, color);
        if (crossed) SLASH.quad(batch, matrix, x, y, size, SocialStyle.RED);
        BufferRenderer.drawWithGlobalProgram(batch.end());
        RenderSystem.disableBlend();
    }

    private void quad(BufferBuilder batch, Matrix4f m, int x, int y, int size, int tint) {
        float u = ordinal() % 5 * CELL / (float) WIDTH;
        float v = ordinal() / 5 * CELL / (float) HEIGHT;
        float u1 = u + CELL / (float) WIDTH, v1 = v + CELL / (float) HEIGHT;
        batch.vertex(m, x, y + size, 0).texture(u, v1).color(tint);
        batch.vertex(m, x + size, y + size, 0).texture(u1, v1).color(tint);
        batch.vertex(m, x + size, y, 0).texture(u1, v).color(tint);
        batch.vertex(m, x, y, 0).texture(u, v).color(tint);
    }

    private static Identifier atlas() {
        if (texture != null) return texture;
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_ARGB);
        Graphics2D sheet = image.createGraphics();
        sheet.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        sheet.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        for (SkySocialGlyphs glyph : values()) {
            Graphics2D g = (Graphics2D) sheet.create(glyph.ordinal() % 5 * CELL, glyph.ordinal() / 5 * CELL, CELL, CELL);
            g.scale(CELL / 32.0, CELL / 32.0);
            g.setColor(Color.WHITE);
            g.setStroke(new BasicStroke(3.8F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            glyph.paint(g);
            g.dispose();
        }
        sheet.dispose();
        NativeImage pixels = new NativeImage(WIDTH, HEIGHT, false);
        // Keep white RGB even at zero alpha so linear sampling never introduces a dark halo.
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                pixels.setColor(x, y, (image.getRGB(x, y) & 0xFF000000) | 0xFFFFFF);
            }
        }
        NativeImageBackedTexture masks = new NativeImageBackedTexture(pixels);
        texture = MinecraftClient.getInstance().getTextureManager().registerDynamicTexture("blocksocial_controls", masks);
        masks.setFilter(true, false);
        return texture;
    }

    private void paint(Graphics2D g) {
        Path2D p = new Path2D.Float();
        switch (this) {
            case BACK, NEXT -> {
                if (this == NEXT) g.rotate(Math.PI, 16, 16);
                p.moveTo(22, 4); p.lineTo(10, 16); p.lineTo(22, 28);
                g.draw(p);
            }
            case SEND -> {
                g.drawLine(16, 5, 16, 28);
                p.moveTo(5, 16); p.lineTo(16, 5); p.lineTo(27, 16);
                g.draw(p);
            }
            case COMPOSE -> {
                g.setStroke(new BasicStroke(3F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                p.moveTo(15, 6); p.lineTo(9, 6); p.quadTo(4, 6, 4, 11);
                p.lineTo(4, 23); p.quadTo(4, 28, 9, 28); p.lineTo(21, 28);
                p.quadTo(26, 28, 26, 23); p.lineTo(26, 17);
                g.draw(p);
                g.drawLine(13, 19, 28, 4);
            }
            case TAIL_LEFT, TAIL_RIGHT -> {
                if (this == TAIL_RIGHT) { g.translate(32, 0); g.scale(-1, 1); }
                p.moveTo(12, 1); p.curveTo(12, 17, 10, 25, 1, 30);
                p.quadTo(17, 31, 31, 21); p.lineTo(31, 1); p.closePath();
                g.fill(p);
            }
            case HEART, OUTLINE -> {
                p.moveTo(16, 28);
                p.curveTo(10, 23, 3, 18, 3, 11);
                p.curveTo(3, 4, 11, 1, 16, 8);
                p.curveTo(21, 1, 29, 4, 29, 11);
                p.curveTo(29, 18, 22, 23, 16, 28);
                p.closePath();
                if (this == HEART) g.fill(p);
                g.draw(p);
            }
            case SHARE -> {
                g.drawLine(16, 4, 16, 20);
                g.drawPolyline(new int[]{9, 16, 23}, new int[]{11, 4, 11}, 3);
                p.moveTo(4, 16); p.lineTo(4, 24); p.quadTo(4, 28, 8, 28);
                p.lineTo(24, 28); p.quadTo(28, 28, 28, 24); p.lineTo(28, 16);
                g.draw(p);
            }
            case BUBBLE -> {
                p.moveTo(6, 28); p.lineTo(7, 22); p.curveTo(-1, 16, 3, 4, 16, 4);
                p.curveTo(34, 4, 33, 27, 14, 24); p.closePath();
                g.draw(p);
            }
            case INFO -> {
                g.drawOval(3, 3, 26, 26); g.fillOval(14, 8, 4, 4); g.drawLine(16, 16, 16, 23);
            }
            case TRASH -> {
                g.drawLine(4, 8, 28, 8); g.drawLine(12, 3, 20, 3);
                p.moveTo(7, 10); p.lineTo(8, 25); p.quadTo(8, 28, 12, 28);
                p.lineTo(20, 28); p.quadTo(24, 28, 24, 25); p.lineTo(25, 10);
                g.draw(p); g.drawLine(16, 14, 16, 22);
            }
            case PLUS -> {
                g.drawLine(4, 16, 28, 16); g.drawLine(16, 4, 16, 28);
            }
            case PERSON -> {
                g.fillOval(9, 2, 14, 14);
                p.moveTo(4, 28); p.curveTo(4, 14, 28, 14, 28, 28); p.quadTo(16, 31, 4, 28);
                g.fill(p);
            }
            case PENCIL -> {
                g.rotate(Math.PI / 4, 16, 16);
                g.fillRoundRect(11, 0, 10, 6, 4, 4); g.fillRect(11, 9, 10, 16);
                g.fillPolygon(new int[]{11, 21, 16}, new int[]{25, 25, 33}, 3);
            }
            case GEAR -> {
                g.drawOval(6, 6, 20, 20); g.fillOval(13, 13, 6, 6);
                for (int i = 0; i < 8; i++) {
                    g.drawLine(16, 3, 16, 5); g.rotate(Math.PI / 4, 16, 16);
                }
            }
            case HOME -> {
                g.drawPolyline(new int[]{3, 16, 29}, new int[]{15, 4, 15}, 3);
                g.drawPolyline(new int[]{7, 7, 25, 25}, new int[]{13, 27, 27, 13}, 4);
                g.drawLine(16, 27, 16, 21);
            }
            case PHONE, END -> {
                if (this == END) {
                    g.translate(16, 20);
                    g.rotate(Math.PI * 0.75);
                    g.scale(0.82, 0.82);
                    g.translate(-16, -16);
                }
                p.moveTo(4, 4); p.quadTo(8, 1, 11, 4); p.lineTo(14, 10);
                p.quadTo(15, 12, 11, 15); p.quadTo(13, 19, 18, 21);
                p.quadTo(21, 17, 23, 18); p.lineTo(29, 21);
                p.curveTo(32, 25, 27, 31, 22, 29); p.curveTo(10, 26, -1, 10, 4, 4);
                g.fill(p);
            }
            case VIDEO -> {
                g.fillRoundRect(2, 6, 18, 20, 7, 7);
                p.moveTo(23, 12); p.lineTo(28, 8); p.quadTo(30, 7, 30, 10);
                p.lineTo(30, 22); p.quadTo(30, 25, 28, 24); p.lineTo(23, 20);
                g.fill(p);
            }
            case PIN -> {
                p.moveTo(16, 29); p.curveTo(-12, -4, 44, -4, 16, 29); p.closePath();
                g.draw(p); g.fillOval(12, 9, 8, 8);
            }
            case LOCK -> {
                g.drawRoundRect(8, 3, 16, 20, 16, 16); g.fillRoundRect(3, 12, 26, 18, 6, 6);
            }
            case CHECK -> g.drawPolyline(new int[]{6, 13, 26}, new int[]{16, 23, 9}, 3);
            case MICROPHONE -> {
                g.fillRoundRect(10, 1, 12, 17, 12, 12);
                p.moveTo(5, 13); p.curveTo(5, 26, 27, 26, 27, 13);
                g.draw(p); g.drawLine(16, 23, 16, 29); g.drawLine(11, 29, 21, 29);
            }
            case FLIP -> {
                g.drawArc(4, 4, 24, 24, 23, 140); g.drawArc(4, 4, 24, 24, 203, 140);
                g.drawPolyline(new int[]{3, 4, 11}, new int[]{5, 13, 11}, 3);
                g.drawPolyline(new int[]{21, 28, 29}, new int[]{21, 19, 27}, 3);
            }
            case SLASH -> g.drawLine(4, 4, 28, 28);
            case SPEAKER -> {
                g.fillRoundRect(2, 11, 9, 10, 3, 3);
                p.moveTo(7, 12); p.lineTo(14, 6); p.quadTo(16, 4, 16, 8); p.lineTo(16, 24);
                p.quadTo(16, 28, 14, 26); p.lineTo(7, 20); g.fill(p);
                g.setStroke(new BasicStroke(2.8F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.drawArc(9, 8, 14, 16, -40, 80); g.drawArc(7, 3, 22, 26, -42, 84);
            }
            case MINIMIZE -> {
                g.drawRoundRect(3, 5, 26, 22, 5, 5);
                g.fillRoundRect(14, 14, 11, 9, 3, 3);
            }
        }
    }
}
