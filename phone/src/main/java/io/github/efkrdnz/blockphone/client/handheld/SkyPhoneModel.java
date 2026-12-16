package io.github.efkrdnz.blockphone.client.handheld;

import io.github.efkrdnz.blockphone.client.screen.ModernIcons;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import org.joml.Matrix4f;

/** A rounded metal shell. Model coordinates keep the live 90 by 150 display at (5,12). */
public final class SkyPhoneModel {
    static final float WIDTH_SCALE = 8F / 9F;
    private static final List<Part> PARTS = new ArrayList<>();
    private static final int EDGE = 0xFF5D7392;
    private static final int GLASS = 0xFF101827;
    private static final int SILVER = 0xFFB2CDE6;
    private static final float U = 506F / 512, V = 634F / 640;

    static {
        // Machined edge, glass, camera deck and three stepped lenses.
        part(1, 7, 98, 161, 8, 0, 7, EDGE);
        part(2, 8, 96, 159, 7, -0.24F, 0, GLASS);
        part(2, 8, 96, 159, 7, 7, 7.4F, 0xFF324B6A);
        part(9, 15, 82, 27, 10, 7.4F, 9.5F, 0xFF21334E);
        for (int x : new int[] {31, 53, 75}) {
            part(x-10, 18, 20, 20, 10, 9.5F, 11, SILVER);
            part(x-9, 19, 18, 18, 9, 11, 12, 0xFF0B142A);
            part(x-6, 22, 12, 12, 6, 12, 12.25F, 0xFF374B81);
            part(x-4, 24, 8, 8, 4, 12.25F, 12.5F, 0xFF101629);
            part(x, 23, 4, 4, 2, 12.5F, 12.65F, 0xFF8FE5FF);
        }
        part(13, 25, 6, 6, 3, 9.5F, 10, 0xFFFFF4CF);
        part(15, 34, 2, 2, 1, 9.5F, 10, GLASS);
        // Side keys, earpiece and gesture line.
        part(0, 46, 2, 12, 1, 2, 5, SILVER);
        part(0, 61, 2, 12, 1, 2, 5, SILVER);
        part(98, 53, 2, 18, 1, 2, 5, SILVER);
        part(41, 9, 18, 1.5F, 0.75F, -0.34F, -0.24F, 0xFF415367);
        part(61, 9, 2, 2, 1, -0.34F, -0.24F, 0xFF4664A0);
        part(35, 164, 30, 1.5F, 0.75F, -0.34F, -0.24F, SILVER);
    }

    private SkyPhoneModel() {
    }

    private record Part(float[] x, float[] y, float[] nx, float[] ny, float front, float back, int color) {
    }

    private static void part(float x, float y, float w, float h, float r, float front, float back, int color) {
        // The lifted case fills most of the window. Keep its arcs smooth at high GUI scales.
        int steps = front <= 0 && r > 3 ? 12 : Math.max(3, (int) Math.ceil(2 * Math.sqrt(r)));
        float[] xs = new float[4 * (steps + 1)];
        float[] ys = new float[xs.length];
        float[] nx = new float[xs.length], ny = new float[xs.length];
        for (int i = 0; i < xs.length; i++) {
            int corner = i / (steps + 1);
            double angle = (corner + i % (steps + 1) / (double) steps) * Math.PI / 2;
            nx[i] = (float) Math.cos(angle);
            ny[i] = (float) Math.sin(angle);
            xs[i] = x + (corner == 0 || corner == 3 ? w - r : r) + r * nx[i];
            ys[i] = y + (corner < 2 ? h - r : r) + r * ny[i];
        }
        PARTS.add(new Part(xs, ys, nx, ny, front, back, color));
    }

    static void body(MatrixStack matrices, VertexConsumerProvider consumers, int light, boolean lifted) {
        drawShell(matrices, consumers, light, lifted, false);
    }

    private static void drawShell(MatrixStack matrices, VertexConsumerProvider consumers, int light,
                                  boolean lifted, boolean thirdPerson) {
        VertexConsumer vc = consumers.getBuffer(RenderLayer.getEntityCutoutNoCull(ModernIcons.atlas()));
        MatrixStack.Entry e = matrices.peek();
        for (Part p : PARTS) {
            // The screen always faces the local player. Skip the occluded camera assembly.
            if (!thirdPerson && p.front >= 7F) continue;
            if (lifted && p.front < -0.3F) {
                continue; // Flat overlay supplies the gesture bar when the phone reaches the face.
            }
            // A convex cap is a fan of quads; its last triangle repeats the starting vertex.
            float[] x = p.x, y = p.y;
            for (int i = 1; i < x.length - 1; i += 2) {
                int end = Math.min(i + 2, x.length - 1);
                for (int face = 0; face < 2; face++) {
                    float z = face == 0 ? p.front : p.back;
                    int normal = face == 0 ? -1 : 1;
                    vertex(vc,e,x[0],y[0],z,p.color,light,0,0,normal);
                    vertex(vc,e,x[i],y[i],z,p.color,light,0,0,normal);
                    vertex(vc,e,x[i+1],y[i+1],z,p.color,light,0,0,normal);
                    vertex(vc,e,x[end],y[end],z,p.color,light,0,0,normal);
                }
            }
            for (int i = 0; i < x.length; i++) {
                int j = (i + 1) % x.length;
                if (x[i] == x[j] && y[i] == y[j]) continue;
                vertex(vc,e,x[i],y[i],p.front,p.color,light,p.nx[i],p.ny[i],0);
                vertex(vc,e,x[j],y[j],p.front,p.color,light,p.nx[j],p.ny[j],0);
                vertex(vc,e,x[j],y[j],p.back,p.color,light,p.nx[j],p.ny[j],0);
                vertex(vc,e,x[i],y[i],p.back,p.color,light,p.nx[i],p.ny[i],0);
            }
        }
        float pixel = SkyGlass.pixel(e.getPositionMatrix());
        softenRim(e, consumers, light, PARTS.getFirst(), pixel, false);
        if (!thirdPerson) {
            // The exposed metal side and the front glass each have a separate silhouette.
            softenRim(e, consumers, light, PARTS.getFirst(), pixel, true);
            softenRim(e, consumers, light, PARTS.get(1), pixel * 0.8F, false);
        }
    }

    /** A single outward fade around the metal silhouette. Its width follows the projected size. */
    private static void softenRim(MatrixStack.Entry e, VertexConsumerProvider consumers, int light,
                                  Part p, float fade, boolean rear) {
        Matrix4f m = e.getPositionMatrix();
        int normal = (m.m22() < 0) != rear ? -1 : 1;
        float z = normal < 0 ? p.front : p.back;
        int clear = p.color & 0x00FFFFFF;
        VertexConsumer vc = consumers.getBuffer(RenderLayer.getEntityTranslucent(ModernIcons.atlas()));
        for (int i = 0; i < p.x.length; i++) {
            int j = (i + 1) % p.x.length;
            vertex(vc, e, p.x[i], p.y[i], z, p.color, light, 0, 0, normal);
            vertex(vc, e, p.x[j], p.y[j], z, p.color, light, 0, 0, normal);
            vertex(vc, e, p.x[j] + p.nx[j] * fade, p.y[j] + p.ny[j] * fade, z, clear, light, 0, 0, normal);
            vertex(vc, e, p.x[i] + p.nx[i] * fade, p.y[i] + p.ny[i] * fade, z, clear, light, 0, 0, normal);
        }
    }

    static void thirdPerson(MatrixStack matrices, VertexConsumerProvider consumers, int light) {
        matrices.scale(WIDTH_SCALE, 1, 1);
        matrices.translate(-50, -168, 0);
        drawShell(matrices, consumers, light, false, true);
        // A neutral idle screen for observers. Never mirror the viewer's personal apps onto another player.
        VertexConsumer vc = consumers.getBuffer(RenderLayer.getText(ModernIcons.atlas()));
        SkyGlass.draw(matrices, vc, 90, 150, -0.4F, false, false, true);
    }

    private static void vertex(VertexConsumer vc, MatrixStack.Entry e, float x, float y, float z,
                               int color, int light, float nx, float ny, float nz) {
        vc.vertex(e.getPositionMatrix(), x,y,z).color(color).texture(U,V).overlay(OverlayTexture.DEFAULT_UV)
                .light(light).normal(e,nx,ny,nz);
    }
}
