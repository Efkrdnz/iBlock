package io.github.efkrdnz.blockphone.client.screen;

import net.minecraft.client.font.GlyphAtlasTexture;
import net.minecraft.client.font.GlyphRenderer;
import net.minecraft.client.font.RenderableGlyph;
import net.minecraft.client.font.TextRenderLayerSet;
import net.minecraft.client.texture.NativeImage;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL33;

/** An intensity atlas for the oversampled Sky typeface, never for bitmap icons. */
public final class SkyGlyphAtlas extends GlyphAtlasTexture {
    private static final int SIDE = 256; // GlyphAtlasTexture's slot tree
    private static final int LEVELS = 2; // 4x Sky type -> 2x -> 1x
    private static final int PAD = 5;
    private boolean dirty;

    public SkyGlyphAtlas(TextRenderLayerSet layers) {
        super(layers, false);
        // Vanilla allocates empty storage without defining the texels between letters.
        // Clear it once so both the filter and the lower resolutions see zero coverage.
        bindTexture();
        try (NativeImage clear = new NativeImage(NativeImage.Format.LUMINANCE, SIDE, SIDE, true)) {
            clear.upload(0, 0, 0, false);
        }
        if (useAlphaMask()) {
            // The regular text shader tints white by the vertex colour, applying
            // coverage once as alpha. The intensity shader also multiplies RGB,
            // which nearly erases fine white strokes over a dark background.
            parameter(GL33.GL_TEXTURE_SWIZZLE_R, GL11.GL_ONE);
            parameter(GL33.GL_TEXTURE_SWIZZLE_G, GL11.GL_ONE);
            parameter(GL33.GL_TEXTURE_SWIZZLE_B, GL11.GL_ONE);
            parameter(GL33.GL_TEXTURE_SWIZZLE_A, GL11.GL_RED);
        }
        parameter(GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        parameter(GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        parameter(GL12.GL_TEXTURE_MAX_LEVEL, LEVELS);
        parameter(GL12.GL_TEXTURE_MAX_LOD, LEVELS);
        // Trilinear reconstruction already softens a stem. Favour the sharper
        // level slightly to retain the openings in small 'e', 'ö' and 'ğ'.
        GL11.glTexParameterf(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_LOD_BIAS, -0.375F);
    }

    private static void parameter(int name, int value) {
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, name, value);
    }

    public static boolean useAlphaMask() {
        var gl = GL.getCapabilities();
        return gl.OpenGL33 || gl.GL_ARB_texture_swizzle;
    }

    @Override
    public @Nullable GlyphRenderer getGlyphRenderer(RenderableGlyph glyph) {
        if (glyph.hasColor()) return null;
        GlyphRenderer renderer = super.getGlyphRenderer(new Padded(glyph));
        if (renderer != null) dirty = true;
        return renderer;
    }

    @Override
    public void setFilter(boolean bilinear, boolean mipmap) {
        // Called at batch bind. Generate at most once for all newly uploaded
        // letters in this batch. Zoom and fractional scales then cost no uploads.
        super.setFilter(true, true);
        if (dirty) {
            GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
            dirty = false;
        }
    }

    /**
     * At level 2 a bilinear tap can reach six source texels. Five empty
     * texels plus the atlas's one-texel gap isolate adjacent shapes. Extend
     * the quad to draw the filtered fringe without altering the glyph advance.
     */
    private record Padded(RenderableGlyph glyph) implements RenderableGlyph {
        @Override public int getWidth() { return glyph.getWidth() + PAD * 2; }
        @Override public int getHeight() { return glyph.getHeight() + PAD * 2; }
        @Override public float getOversample() { return glyph.getOversample(); }
        @Override public float getXMin() { return glyph.getXMin() - PAD / getOversample(); }
        @Override public float getYMin() { return glyph.getYMin() - PAD / getOversample(); }
        @Override public boolean hasColor() { return false; }
        @Override public void upload(int x, int y) { glyph.upload(x + PAD, y + PAD); }
    }
}
