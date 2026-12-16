package io.github.efkrdnz.spytech.client;

import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.Vec3d;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector4f;

/**
 * Turns points in the world into points on the screen, using the view of the frame just drawn
 * (yours, or a camera feed's). Used to put GhostNet's boxes and labels on things.
 */
public final class Projection {
    private static final Matrix4f VIEW = new Matrix4f();
    private static final Matrix4f PROJECTION = new Matrix4f();
    private static Vec3d camera = Vec3d.ZERO;

    private Projection() {
    }

    static void register() {
        WorldRenderEvents.LAST.register(Projection::capture);
    }

    private static void capture(WorldRenderContext context) {
        VIEW.set(context.positionMatrix());
        PROJECTION.set(context.projectionMatrix());
        camera = context.camera().getPos();
    }

    /** Where the view was last drawn from. */
    public static Vec3d camera() {
        return camera;
    }

    /** The point in GUI pixels, or null when it is behind the view. */
    @Nullable
    public static Vector2f project(Vec3d point) {
        Vector4f v = new Vector4f((float) (point.x - camera.x), (float) (point.y - camera.y), (float) (point.z - camera.z), 1f);
        VIEW.transform(v);
        PROJECTION.transform(v);
        if (v.w <= 0.05f) {
            return null;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        float x = v.x / v.w;
        float y = v.y / v.w;
        return new Vector2f((x * 0.5f + 0.5f) * client.getWindow().getScaledWidth(),
                (0.5f - y * 0.5f) * client.getWindow().getScaledHeight());
    }
}
