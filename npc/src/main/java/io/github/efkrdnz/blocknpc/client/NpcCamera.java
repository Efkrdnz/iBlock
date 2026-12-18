package io.github.efkrdnz.blocknpc.client;

import com.mojang.blaze3d.systems.RenderSystem;
import io.github.efkrdnz.blocknpc.BlockNpc;
import io.github.efkrdnz.blocknpc.net.NpcPayloads;
import io.github.efkrdnz.blockphone.client.api.PhoneLens;
import io.github.efkrdnz.blockphone.client.api.RemoteLens;
import io.github.efkrdnz.blockphone.client.photo.PhotoStorage;
import io.github.efkrdnz.blockphone.mixin.client.MinecraftClientAccessor;
import io.github.efkrdnz.blocksocial.client.net.SocialClient;
import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.gl.SimpleFramebuffer;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.entity.Entity;
import net.minecraft.util.Util;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/**
 * Takes the photo an NPC takes of you: draws the world once more from its phone, looking at you,
 * into a picture of its own, and sends that to the server. The game's own view never changes.
 */
public final class NpcCamera extends Camera {
    private static final int WIDTH = 576;
    private static final int HEIGHT = 1024;
    private static final float FOV = 60;
    /** BlockSocial takes pictures up to 1.5 MB. */
    private static final int MAX_BYTES = 1_450_000;
    /** The world around the new viewpoint takes a few frames to be ready to draw. */
    private static final long WARM_UP_MS = 600;
    private static final int WARM_UP_FRAMES = 10;
    private static final long GIVE_UP_MS = 8000;
    /** How far in front of its eyes the phone is held. */
    private static final double ARM = 0.5;

    private static final NpcCamera CAMERA = new NpcCamera();
    @Nullable
    private static NpcPayloads.TakePhoto wanted;
    private static long since;
    private static int frames;
    @Nullable
    private static Framebuffer picture;
    @Nullable
    private static Entity drawingFor;

    private NpcCamera() {
    }

    static void init() {
        ClientPlayNetworking.registerGlobalReceiver(NpcPayloads.TakePhoto.ID, (payload, context) -> {
            wanted = payload;
            since = Util.getMeasuringTimeMs();
            frames = 0;
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (wanted != null && Util.getMeasuringTimeMs() - since > GIVE_UP_MS) {
                send(wanted, -1);
                done();
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(NpcCamera::done));
    }

    /** Whether this is the NPC taking the photo now: it isn't in its own picture. */
    public static boolean isPhotographer(Entity entity) {
        return entity == drawingFor && entity != null;
    }

    private static void done() {
        wanted = null;
        if (picture != null) {
            picture.delete();
            picture = null;
        }
    }

    private static void send(NpcPayloads.TakePhoto request, int upload) {
        if (ClientPlayNetworking.canSend(NpcPayloads.PhotoTaken.ID)) {
            ClientPlayNetworking.send(new NpcPayloads.PhotoTaken(request.token(), upload));
        }
    }

    /** Before the game draws the world. */
    public static void beforeWorld(RenderTickCounter ticks) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (wanted == null || drawingFor != null || RemoteLens.isRendering() || PhoneLens.isRenderingLens()
                || client.world == null || client.player == null) {
            return;
        }
        Entity npc = client.world.getEntityById(wanted.npc());
        if (npc == null) {
            return; // Not here yet; given up on after a while.
        }
        NpcPayloads.TakePhoto request = wanted;
        try {
            draw(client, npc, ticks);
            if (++frames < WARM_UP_FRAMES || Util.getMeasuringTimeMs() - since < WARM_UP_MS) {
                return;
            }
            NativeImage image = new NativeImage(WIDTH, HEIGHT, false);
            RenderSystem.bindTexture(picture.getColorAttachment());
            image.loadFromTextureImage(0, true);
            image.mirrorVertically();
            done();
            CompletableFuture.supplyAsync(() -> encode(image), Util.getIoWorkerExecutor()).whenCompleteAsync((png, error) -> {
                if (error != null) {
                    BlockNpc.LOGGER.warn("Could not save an NPC's photo", error);
                }
                if (client.getNetworkHandler() != null) {
                    send(request, error == null ? SocialClient.upload(png) : -1);
                }
            }, client);
        } catch (RuntimeException e) {
            BlockNpc.LOGGER.warn("Could not take an NPC's photo", e);
            send(request, -1);
            done();
        }
    }

    private static byte[] encode(NativeImage image) {
        try (image) {
            byte[] png = image.getBytes();
            for (int side = HEIGHT * 3 / 4; png.length > MAX_BYTES; side = side * 3 / 4) {
                try (NativeImage smaller = PhotoStorage.scaleDown(image, side)) {
                    png = smaller.getBytes();
                }
            }
            return png;
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static void draw(MinecraftClient client, Entity npc, RenderTickCounter ticks) {
        float delta = ticks.getTickDelta(false);
        // From the phone to the middle of the player, so that all of them is in the picture.
        Vec3d eyes = npc.getCameraPosVec(delta);
        Vec3d at = client.player.getCameraPosVec(delta).add(0, -0.6, 0);
        Vec3d phone = eyes.add(at.subtract(eyes).normalize().multiply(ARM));
        Vec3d look = at.subtract(phone);
        float yaw = (float) (MathHelper.atan2(look.z, look.x) * MathHelper.DEGREES_PER_RADIAN) - 90;
        float pitch = (float) -(MathHelper.atan2(look.y, look.horizontalLength()) * MathHelper.DEGREES_PER_RADIAN);

        Framebuffer main = client.getFramebuffer();
        MinecraftClientAccessor access = (MinecraftClientAccessor) client;
        Matrix4f projection = new Matrix4f(RenderSystem.getProjectionMatrix());
        var sorter = RenderSystem.getVertexSorting();
        RenderSystem.getModelViewStack().pushMatrix();
        drawingFor = npc;
        try {
            if (picture == null) {
                picture = new SimpleFramebuffer(WIDTH, HEIGHT, true, MinecraftClient.IS_SYSTEM_MAC) {
                    // The world renderer switches to window-sized buffers and back without
                    // setting the viewport again.
                    @Override
                    public void beginWrite(boolean setViewport) {
                        super.beginWrite(true);
                    }
                };
                picture.setClearColor(0, 0, 0, 1);
            }
            access.blockphone$setFramebuffer(picture);
            picture.clear(MinecraftClient.IS_SYSTEM_MAC);
            picture.beginWrite(true);
            // Third person, so that the game draws you too; then the camera goes to the phone.
            CAMERA.update(client.world, client.player, true, false, delta);
            CAMERA.setRotation(yaw, pitch);
            CAMERA.setPos(phone);
            Matrix4f view = new Matrix4f().rotation(CAMERA.getRotation().conjugate(new Quaternionf()));
            Matrix4f perspective = new Matrix4f().perspective(FOV * MathHelper.RADIANS_PER_DEGREE, WIDTH / (float) HEIGHT, 0.05F,
                    Math.max(64, client.options.getViewDistance().getValue() * 64));
            client.gameRenderer.loadProjectionMatrix(perspective);
            client.worldRenderer.setupFrustum(CAMERA.getPos(), view, perspective);
            client.worldRenderer.render(ticks, false, CAMERA, client.gameRenderer,
                    client.gameRenderer.getLightmapTextureManager(), view, perspective);
            // Far terrain in fog leaves see-through pixels: make them solid.
            picture.beginWrite(true);
            RenderSystem.colorMask(false, false, false, true);
            GL30.glClearBufferfv(GL11.GL_COLOR, 0, new float[]{0, 0, 0, 1});
            RenderSystem.colorMask(true, true, true, true);
        } finally {
            drawingFor = null;
            access.blockphone$setFramebuffer(main);
            main.beginWrite(true);
            RenderSystem.setProjectionMatrix(projection, sorter);
            RenderSystem.getModelViewStack().popMatrix();
            RenderSystem.applyModelViewMatrix();
        }
    }
}
