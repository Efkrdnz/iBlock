package io.github.efkrdnz.blockphone.client.handheld;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import org.joml.Matrix4f;

/** Rounded display geometry. Keeps the original UVs, with a one-pixel coverage ramp at the rim. */
final class SkyGlass {
    private static final int STEPS = 9;
    private static final int COUNT = 4 * (STEPS + 1);
    private static final float[] NX = new float[COUNT];
    private static final float[] NY = new float[COUNT];
    private static final float WIDTH = HandheldScreenTexture.WIDTH, HEIGHT = HandheldScreenTexture.HEIGHT;

    static {
        for (int i = 0; i < COUNT; i++) {
            double angle = (i / (STEPS + 1) + (i % (STEPS + 1)) / (double) STEPS) * Math.PI / 2;
            NX[i] = (float) Math.cos(angle);
            NY[i] = (float) Math.sin(angle);
        }
    }

    private SkyGlass() {}

    static void pointer(VertexConsumer vc, Matrix4f m, HandPointer pointer) {
        float px = pointer.modelX(), py = pointer.modelY();
        float r = HandPointer.SKY_RADIUS;
        float dx = px - Math.clamp(px, r, WIDTH - r), dy = py - Math.clamp(py, r, HEIGHT - r);
        float radius = Math.min(2.3F, r - (float) Math.sqrt(dx * dx + dy * dy)) * 1.25F;
        float x = 5 + px, y = 12 + py;
        int light = LightmapTextureManager.MAX_LIGHT_COORDINATE;
        vc.vertex(m, x-radius, y+radius, -0.61F).color(-1).texture(263F/512, 313F/640).light(light);
        vc.vertex(m, x+radius, y+radius, -0.61F).color(-1).texture(273F/512, 313F/640).light(light);
        vc.vertex(m, x+radius, y-radius, -0.61F).color(-1).texture(273F/512, 303F/640).light(light);
        vc.vertex(m, x-radius, y-radius, -0.61F).color(-1).texture(263F/512, 303F/640).light(light);
    }

    static float pixel(Matrix4f m) {
        float unit = (float) Math.sqrt(m.m10() * m.m10() + m.m11() * m.m11() + m.m12() * m.m12());
        float projection = Math.abs(RenderSystem.getProjectionMatrix().m11());
        float pixels = MinecraftClient.getInstance().getWindow().getFramebufferHeight() * projection * unit * 0.5F;
        return Math.clamp(Math.abs(m.m32()) / Math.max(0.001F, pixels), 0.08F, 0.85F);
    }

    /** One fan for the interior, one strip for the silhouette. No stencil, readback or extra buffer. */
    static void draw(MatrixStack matrices, VertexConsumer vc, float w, float h, float z,
                     boolean landscape, boolean bottomUp, boolean idle) {
        Matrix4f m = matrices.peek().getPositionMatrix();
        float fade = pixel(m) * 0.65F;
        // A letterboxed image has square ends well inside the glass, independent of orientation.
        boolean inset = Math.max(WIDTH - w, HEIGHT - h) >= 2 * HandPointer.SKY_RADIUS;
        float r = Math.min(Math.min(w, h) / 2, inset ? fade : HandPointer.SKY_RADIUS);
        float a = w / 2 - r, b = h / 2 - r;
        float inner = Math.max(0F, r - fade);
        float outer = r + fade;
        float uScale = (idle ? 0.48F : 1F) / (landscape ? h : w);
        float vScale = (idle ? 0.68F : 1F) / (landscape ? w : h);
        if (landscape != bottomUp) vScale = -vScale;
        float midU = idle ? 0.25F : 0.5F, midV = idle ? 0.65F : 0.5F;
        // Walk counterclockwise in the phone's y-down coordinate system.
        float prevX = a + inner, prevY = b, prevOuterX = a + outer, prevOuterY = b;
        for (int i = COUNT - 1; i >= 0; i--) {
            int corner = i / (STEPS + 1);
            float x = corner == 0 || corner == 3 ? a : -a;
            float y = corner < 2 ? b : -b;
            float ix = x + inner * NX[i], iy = y + inner * NY[i];
            float ox = x + outer * NX[i], oy = y + outer * NY[i];
            if ((i & 1) != 0) {
                point(vc,m,0,0,z,-1,landscape,midU,midV,uScale,vScale);
                point(vc,m,prevX,prevY,z,-1,landscape,midU,midV,uScale,vScale);
                point(vc,m,ix,iy,z,-1,landscape,midU,midV,uScale,vScale);
                int next = (i-1) / (STEPS+1);
                float nx = (next == 0 || next == 3 ? a : -a) + inner * NX[i-1];
                float ny = (next < 2 ? b : -b) + inner * NY[i-1];
                point(vc,m,nx,ny,z,-1,landscape,midU,midV,uScale,vScale);
            }
            point(vc,m,prevOuterX,prevOuterY,z,0x00FFFFFF,landscape,midU,midV,uScale,vScale);
            point(vc,m,ox,oy,z,0x00FFFFFF,landscape,midU,midV,uScale,vScale);
            point(vc,m,ix,iy,z,-1,landscape,midU,midV,uScale,vScale);
            point(vc,m,prevX,prevY,z,-1,landscape,midU,midV,uScale,vScale);
            prevX = ix; prevY = iy; prevOuterX = ox; prevOuterY = oy;
        }
    }

    private static void point(VertexConsumer vc, Matrix4f m, float x, float y, float z, int color,
                              boolean rotated, float midU, float midV, float su, float sv) {
        float u = midU + (rotated ? y : x) * su;
        float v = midV + (rotated ? x : y) * sv;
        vc.vertex(m, 50 + x, 87 + y, z).color(color)
                .texture(Math.clamp(u, 0F, 1F), Math.clamp(v, 0F, 1F))
                .light(LightmapTextureManager.MAX_LIGHT_COORDINATE);
    }
}
