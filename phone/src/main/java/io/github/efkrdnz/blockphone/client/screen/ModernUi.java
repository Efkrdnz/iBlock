package io.github.efkrdnz.blockphone.client.screen;

import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.settings.PhoneSettings;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import org.joml.Matrix4f;

/** Sky shapes share the GUI vertex queue. No extra shader, texture binding or flush per shape. */
public final class ModernUi {
    /** Filled action buttons always have white content. Links use the current palette instead. */
    public static final int ACTION = 0xFF1263DA;

    public record Palette(int bg, int card, int ink, int muted, int blue, int line, int tint, int hover) {}
    private static final Palette LIGHT = new Palette(0xFFF1F4FA, 0xFFFFFFFF, 0xFF13213A, 0xFF55657C,
            ACTION, 0xFFDCE3EF, 0xFFE3EEFF, 0xFFD3E6FF);
    private static final Palette DARK = new Palette(0xFF090D15, 0xFF1A2130, 0xFFF2F6FF, 0xFFB2C0D6,
            0xFF81B8FF, 0xFF334057, 0xFF223957, 0xFF304A6E);

    public static boolean dark() {
        return PhoneAppearance.modern() && PhoneSettings.darkMode();
    }

    static Palette darkColors() {
        return DARK;
    }

    /** Resolve at draw time so already-open screens and the handset update on the very next frame. */
    public static Palette colors() {
        return dark() ? DARK : LIGHT;
    }

    private static final Arc[] ARCS = new Arc[129];

    private ModernUi() {
    }

    /** Quarter-circle normals shared by all four corners and all colours of the same radius. */
    private static final class Arc {
        final int steps;
        final float[] u, v, room;

        Arc(int radius) {
            steps = Math.max(3, (int) Math.ceil(2.5 * Math.sqrt(radius)));
            u = new float[steps + 1];
            v = new float[steps + 1];
            room = new float[steps + 1];
            for (int i = 0; i <= steps; i++) {
                u[i] = v[steps - i] = i == steps ? 0 : (float) Math.cos(i * Math.PI / (2 * steps));
            }
            // Even the antialiased fringe stays in this corner's own square.
            for (int i = 0; i <= steps; i++) {
                room[i] = radius / Math.max(u[i], v[i]) - radius;
            }
        }
    }

    private enum Shape { FILL, STROKE, OUTSIDE }

    public static void round(DrawContext ctx, int x, int y, int w, int h, int radius, int color) {
        shape(ctx, x, y, w, h, radius, color, Shape.FILL);
    }

    public static void stroke(DrawContext ctx, int x, int y, int w, int h, int radius, int color) {
        shape(ctx, x, y, w, h, radius, color, w <= 2 || h <= 2 ? Shape.FILL : Shape.STROKE);
    }

    /** Inverse corner coverage for the screen cutout, without covering its interior. */
    public static void corners(DrawContext ctx, int x, int y, int w, int h, int radius, int color) {
        shape(ctx, x, y, w, h, radius, color, Shape.OUTSIDE);
    }

    /** Only at an immediate texture draw or a change of scissor, never between shapes. */
    public static void finishLayer(DrawContext ctx) {
        ctx.getVertexConsumers().draw(RenderLayer.getGui());
    }

    private static void shape(DrawContext ctx, int x, int y, int w, int h, int radius, int color, Shape shape) {
        if (w <= 0 || h <= 0 || (color >>> 24) == 0) return;
        int r = Math.clamp(radius, 0, Math.min(ARCS.length - 1, Math.min(w, h) / 2));
        Matrix4f m = ctx.getMatrices().peek().getPositionMatrix();
        VertexConsumer vc = ctx.getVertexConsumers().getBuffer(RenderLayer.getGui());
        int right = x + w, bottom = y + h;
        // Non-overlapping slices keep flat surfaces and translucent borders at a constant alpha.
        if (shape == Shape.FILL) {
            rect(vc, m, x, y + r, right, bottom - r, color);
            rect(vc, m, x + r, y, right - r, y + r, color);
            rect(vc, m, x + r, bottom - r, right - r, bottom, color);
        } else if (shape == Shape.STROKE) {
            int inset = Math.max(1, r);
            rect(vc, m, x + r, y, right - r, y + 1, color);
            rect(vc, m, x + r, bottom - 1, right - r, bottom, color);
            rect(vc, m, x, y + inset, x + 1, bottom - inset, color);
            rect(vc, m, right - 1, y + inset, right, bottom - inset, color);
        }
        if (r == 0) return;
        // One physical pixel of interpolated coverage, even at high GUI scales.
        float scale = (float) MinecraftClient.getInstance().getWindow().getScaleFactor();
        scale *= (float) Math.sqrt(m.m00() * m.m00() + m.m01() * m.m01());
        if (r == 1 && scale <= 1F) {
            // A one-pixel quadrant covers exactly pi/4 of its square. Centre sampling alone
            // would turn the smallest dot or the ends of a two-pixel pill back into a box.
            double coverage = shape == Shape.OUTSIDE ? 1 - Math.PI / 4 : Math.PI / 4;
            int edge = ((int) Math.round((color >>> 24) * coverage) << 24) | (color & 0x00FFFFFF);
            rect(vc, m, x, y, x + 1, y + 1, edge);
            rect(vc, m, right - 1, y, right, y + 1, edge);
            rect(vc, m, x, bottom - 1, x + 1, bottom, edge);
            rect(vc, m, right - 1, bottom - 1, right, bottom, edge);
            return;
        }
        Arc arc = ARCS[r];
        if (arc == null) ARCS[r] = arc = new Arc(r);
        float half = Math.min(0.5F, 0.55F / Math.max(1F, scale));
        corner(vc, m, arc, right - r, bottom - r, 1, 1, r, half, color, shape);
        corner(vc, m, arc, x + r, bottom - r, -1, 1, r, half, color, shape);
        corner(vc, m, arc, x + r, y + r, -1, -1, r, half, color, shape);
        corner(vc, m, arc, right - r, y + r, 1, -1, r, half, color, shape);
    }

    private static void rect(VertexConsumer vc, Matrix4f m, int x, int y, int right, int bottom, int color) {
        if (x >= right || y >= bottom) return;
        vc.vertex(m, x, bottom, 0).color(color);
        vc.vertex(m, right, bottom, 0).color(color);
        vc.vertex(m, right, y, 0).color(color);
        vc.vertex(m, x, y, 0).color(color);
    }

    private static void corner(VertexConsumer vc, Matrix4f m, Arc arc, int cx, int cy,
                               int sx, int sy, int r, float half, int color, Shape shape) {
        // Preserve the winding when mirroring. At each axis the arc meets a pixel-aligned slice.
        int step = sx == sy ? 1 : -1;
        int start = step == 1 ? 0 : arc.steps;
        float ax = sx * arc.u[start], ay = sy * arc.v[start];
        float af = 0;
        int clear = color & 0x00FFFFFF;
        boolean outside = shape == Shape.OUTSIDE;
        for (int i = 1; i <= arc.steps; i++) {
            int j = start + step * i;
            float bx = sx * arc.u[j], by = sy * arc.v[j];
            float bf = Math.min(half, arc.room[j]);
            float aOuter = r + af, bOuter = r + bf;
            float aInner = r - af, bInner = r - bf;
            strip(vc, m, cx, cy, ax, ay, bx, by, aOuter, bOuter, aInner, bInner,
                    outside ? color : clear, outside ? clear : color);
            if (outside) {
                vc.vertex(m, cx + sx * r, cy + sy * r, 0).color(color);
                vc.vertex(m, cx + ax * aOuter, cy + ay * aOuter, 0).color(color);
                vc.vertex(m, cx + bx * bOuter, cy + by * bOuter, 0).color(color);
                vc.vertex(m, cx + sx * r, cy + sy * r, 0).color(color);
            } else if (shape == Shape.FILL || r == 1) {
                strip(vc, m, cx, cy, ax, ay, bx, by, aInner, bInner, 0, 0, color, color);
            } else {
                strip(vc, m, cx, cy, ax, ay, bx, by, aInner, bInner, aOuter - 1, bOuter - 1, color, color);
                strip(vc, m, cx, cy, ax, ay, bx, by, aOuter - 1, bOuter - 1, aInner - 1, bInner - 1, color, clear);
            }
            ax = bx;
            ay = by;
            af = bf;
        }
    }

    private static void strip(VertexConsumer vc, Matrix4f m, int x, int y, float ax, float ay, float bx, float by,
                              float ao, float bo, float ai, float bi, int outer, int inner) {
        vc.vertex(m, x + ax * ao, y + ay * ao, 0).color(outer);
        vc.vertex(m, x + ax * ai, y + ay * ai, 0).color(inner);
        vc.vertex(m, x + bx * bi, y + by * bi, 0).color(inner);
        vc.vertex(m, x + bx * bo, y + by * bo, 0).color(outer);
    }
}
