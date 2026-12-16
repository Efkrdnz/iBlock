package io.github.efkrdnz.blockphone.client.photo;

import com.mojang.blaze3d.systems.RenderSystem;
import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import org.joml.Matrix4f;

/** Helpers to draw photo textures fitted or cropped into a box. */
public final class PhotoDrawing {
    private PhotoDrawing() {
    }

    /** Draws the whole photo as large as fits in the box, centred (letterboxed). */
    public static void drawContained(DrawContext ctx, PhotoTexture photo, int x, int y, int width, int height) {
        float scale = Math.min(width / (float) photo.width(), height / (float) photo.height());
        int w = Math.max(1, Math.round(photo.width() * scale));
        int h = Math.max(1, Math.round(photo.height() * scale));
        int dx = x + (width - w) / 2;
        int dy = y + (height - h) / 2;
        if (PhoneAppearance.modern()) ModernUi.finishLayer(ctx);
        ctx.drawTexture(photo.id(), dx, dy, w, h, 0, 0, photo.width(), photo.height(), photo.width(), photo.height());
    }

    /** Fills the box with the middle of the photo, cropping what does not fit. */
    public static void drawCovered(DrawContext ctx, PhotoTexture photo, int x, int y, int width, int height) {
        float scale = Math.max(width / (float) photo.width(), height / (float) photo.height());
        int regionWidth = Math.min(photo.width(), Math.round(width / scale));
        int regionHeight = Math.min(photo.height(), Math.round(height / scale));
        int u = (photo.width() - regionWidth) / 2;
        int v = (photo.height() - regionHeight) / 2;
        if (PhoneAppearance.modern()) ModernUi.finishLayer(ctx);
        ctx.drawTexture(photo.id(), x, y, width, height, u, v, regionWidth, regionHeight, photo.width(), photo.height());
    }

    // One set of normals for every thumbnail, in clockwise screen order starting at the top right.
    private static final int STEPS = 12;
    private static final float[] NX = new float[4 * (STEPS + 1)];
    private static final float[] NY = new float[NX.length];
    static {
        for (int i = 0; i < NX.length; i++) {
            double angle = (i / (STEPS + 1) - 1 + i % (STEPS + 1) / (double) STEPS) * Math.PI / 2;
            NX[i] = (float) Math.cos(angle);
            NY[i] = (float) Math.sin(angle);
        }
    }

    /** Centre-cropped Sky thumbnail. Only a one-pixel rim fades, the source texture stays untouched. */
    public static void drawRounded(DrawContext ctx, PhotoTexture photo, int x, int y, int size, int radius) {
        if (size <= 0) return;
        float r = Math.min(radius, size * 0.5f);
        float source = Math.min(photo.width(), photo.height());
        float du = source / (size * (float) photo.width());
        float dv = source / (size * (float) photo.height());
        float half = size * 0.5f;
        Matrix4f m = ctx.getMatrices().peek().getPositionMatrix();
        float scale = (float) (MinecraftClient.getInstance().getWindow().getScaleFactor() * Math.hypot(m.m00(), m.m01()));
        float feather = Math.min(r, 1.1f / Math.max(1f, scale));
        ModernUi.finishLayer(ctx);
        RenderSystem.setShader(GameRenderer::getPositionTexColorProgram);
        RenderSystem.setShaderTexture(0, photo.id());
        RenderSystem.enableBlend();
        try {
            BufferBuilder b = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_TEXTURE_COLOR);
            float ax = r, ay = 0, ix = r, iy = feather;
            for (int i = 0; i < NX.length; i++) {
                int corner = i / (STEPS + 1);
                float cx = corner < 2 ? size - r : r;
                float cy = corner == 0 || corner == 3 ? r : size - r;
                float bx = cx + r * NX[i], by = cy + r * NY[i];
                float jx = bx - feather * NX[i], jy = by - feather * NY[i];
                // Fan to the centre and a translucent strip around the perimeter in one draw.
                point(b, m, x, y, ix, iy, half, du, dv, 0xFFFFFFFF);
                point(b, m, x, y, half, half, half, du, dv, 0xFFFFFFFF);
                point(b, m, x, y, half, half, half, du, dv, 0xFFFFFFFF);
                point(b, m, x, y, jx, jy, half, du, dv, 0xFFFFFFFF);
                point(b, m, x, y, ax, ay, half, du, dv, 0x00FFFFFF);
                point(b, m, x, y, ix, iy, half, du, dv, 0xFFFFFFFF);
                point(b, m, x, y, jx, jy, half, du, dv, 0xFFFFFFFF);
                point(b, m, x, y, bx, by, half, du, dv, 0x00FFFFFF);
                ax = bx;
                ay = by;
                ix = jx;
                iy = jy;
            }
            BufferRenderer.drawWithGlobalProgram(b.end());
        } finally {
            RenderSystem.disableBlend();
        }
    }

    private static void point(BufferBuilder b, Matrix4f m, int x, int y, float dx, float dy, float half,
                              float du, float dv, int tint) {
        b.vertex(m, x + dx, y + dy, 0).texture(0.5F + (dx - half) * du, 0.5F + (dy - half) * dv).color(tint);
    }
}
