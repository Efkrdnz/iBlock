package io.github.efkrdnz.blocktech.client;

import com.mojang.blaze3d.systems.RenderSystem;
import io.github.efkrdnz.blockphone.client.api.PhoneLens;
import io.github.efkrdnz.blockphone.client.api.RemoteLens;
import io.github.efkrdnz.blockphone.mixin.client.MinecraftClientAccessor;
import io.github.efkrdnz.blocktech.BlockTech;
import io.github.efkrdnz.blocktech.block.CameraMount;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.gl.SimpleFramebuffer;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.util.Util;
import net.minecraft.util.math.BlockPos;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

/** One extra world pass before vanilla sets up the player's frustum and draws the main view.
 * No nested GameRenderer call, camera entity swap, crosshair targeting, hand or HUD pass. */
public final class SecurityLens extends Camera {
    private static BlockPos rendering;
    private Framebuffer target;
    private long nextFrame;
    private boolean ready;
    private boolean failed;

    public static void beforeWorld(RenderTickCounter ticks) {
        if (rendering != null || CameraFeed.active() || RemoteLens.isRendering() || PhoneLens.isRenderingSelfie()) return;
        PhoneCameraScreen screen = PhoneCameraScreen.current();
        if (screen != null) screen.capture(ticks);
    }

    static boolean inside(BlockPos pos) {
        return pos.equals(rendering);
    }

    Framebuffer picture() { return ready ? target : null; }
    boolean failed() { return failed; }

    void invalidate() {
        ready = failed = false;
        nextFrame = 0;
    }

    void close() {
        invalidate();
        reset();
        if (target != null) target.delete();
        target = null;
    }

    void capture(MinecraftClient client, RenderTickCounter ticks, CameraFeedScreen controls) {
        long now = Util.getMeasuringTimeMs();
        if (now < nextFrame || failed) return;
        nextFrame = now + 100;
        Framebuffer main = client.getFramebuffer();
        MinecraftClientAccessor access = (MinecraftClientAccessor) client;
        Matrix4f projection = new Matrix4f(RenderSystem.getProjectionMatrix());
        var sorter = RenderSystem.getVertexSorting();
        RenderSystem.getModelViewStack().pushMatrix();
        rendering = controls.camera().pos();
        try {
            if (target == null) {
                target = new SimpleFramebuffer(512, 288, true, MinecraftClient.IS_SYSTEM_MAC) {
                    // Vanilla clears window-sized outlines between terrain and entities and
                    // rebinds the world with beginWrite(false). Restore the lens viewport too.
                    @Override
                    public void beginWrite(boolean setViewport) {
                        super.beginWrite(true);
                    }
                };
                target.setTexFilter(org.lwjgl.opengl.GL11.GL_LINEAR);
                target.setClearColor(0, 0, 0, 1);
            }
            access.blockphone$setFramebuffer(target);
            target.clear(MinecraftClient.IS_SYSTEM_MAC);
            target.beginWrite(true);
            // Third person includes the player in the picture. Only this private Camera moves.
            update(client.world, client.player, true, false, ticks.getTickDelta(false));
            setRotation(controls.yaw(), controls.pitch());
            setPos(CameraMount.lens(rendering, controls.yaw(), controls.pitch()));
            Matrix4f view = new Matrix4f().rotation(getRotation().conjugate(new Quaternionf()));
            Matrix4f perspective = new Matrix4f().perspective((float) Math.toRadians(70 / controls.zoom()),
                    16f / 9, 0.05f, Math.max(64, client.options.getViewDistance().getValue() * 64));
            client.gameRenderer.loadProjectionMatrix(perspective);
            client.worldRenderer.setupFrustum(getPos(), view, perspective);
            client.worldRenderer.render(ticks, false, this, client.gameRenderer,
                    client.gameRenderer.getLightmapTextureManager(), view, perspective);
            // Sky fog can clear to transparent RGB. Keep its color when the GUI shader
            // samples this texture instead of discarding pixels along the horizon.
            target.beginWrite(true);
            RenderSystem.colorMask(false, false, false, true);
            try {
                org.lwjgl.opengl.GL30.glClearBufferfv(org.lwjgl.opengl.GL11.GL_COLOR, 0, new float[]{0, 0, 0, 1});
            } finally {
                RenderSystem.colorMask(true, true, true, true);
            }
            ready = true;
        } catch (RuntimeException error) {
            ready = false;
            failed = true;
            BlockTech.LOGGER.warn("Unable to render the linked camera", error);
        } finally {
            rendering = null;
            access.blockphone$setFramebuffer(main);
            main.beginWrite(true);
            RenderSystem.setProjectionMatrix(projection, sorter);
            RenderSystem.getModelViewStack().popMatrix();
            RenderSystem.applyModelViewMatrix();
        }
    }
}
