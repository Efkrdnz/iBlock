package io.github.efkrdnz.blockphone.client.api;

import io.github.efkrdnz.blockphone.client.camera.SelfieCamera;
import io.github.efkrdnz.blockphone.mixin.client.GameRendererAccessor;
import io.github.efkrdnz.blockphone.mixin.client.MinecraftClientAccessor;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.gl.SimpleFramebuffer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.option.Perspective;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.Util;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import org.jetbrains.annotations.Nullable;

/**
 * Someone else's front camera: a selfie of another entity, as if it held a phone at arm's
 * length the way the player's front camera ({@link PhoneLens}) holds one. Used for video calls
 * with contacts that aren't players, such as maids. Like the front camera, it draws the world a
 * second time into a frame buffer of its own; the game's own view is never changed.
 *
 * <p>Ask for it every tick with {@link #request}, and draw it with {@link #draw}.
 */
public final class RemoteLens {
    private static final int REQUEST_TICKS = 3;
    /** Draws the world at most this often (about 20 times a second). */
    private static final long FRAME_MS = 50L;
    private static final long FREE_AFTER_MS = 5000L;
    /** Where the phone is held, as in {@link SelfieCamera}: in front, to the right and above the eyes. */
    private static final double REACH = 1.25;
    private static final double SIDE = 0.30;
    private static final double RAISE = 0.2;
    private static final double AIM_DROP = 0.45;
    private static final double WALL_MARGIN = 0.15;

    @Nullable
    private static Entity subject;
    private static double eyeDrop;
    private static long requestedAt = -1;
    private static long ticks;
    @Nullable
    private static Framebuffer picture;
    private static boolean pictureOf;
    private static boolean rendering;
    private static long lastFrameAt;
    private static long lastActiveAt;

    private RemoteLens() {
    }

    public static void init() {
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.START_CLIENT_TICK.register(client -> ticks++);
    }

    /**
     * Keeps a selfie of {@code entity} coming for the next few ticks; call every tick.
     *
     * @param eyeDrop how far below its standing eyes its face is drawn (a sitting pet, say)
     */
    public static void request(Entity entity, double eyeDrop) {
        if (subject != entity) {
            pictureOf = false;
        }
        subject = entity;
        RemoteLens.eyeDrop = eyeDrop;
        requestedAt = ticks;
    }

    public static boolean active() {
        return subject != null && requestedAt >= 0 && ticks - requestedAt <= REQUEST_TICKS && !subject.isRemoved();
    }

    /** True while the world is being drawn for this camera. */
    public static boolean isRendering() {
        return rendering;
    }

    /** Whether {@code entity} is the one holding the phone, being drawn now. */
    public static boolean isSubject(@Nullable Entity entity) {
        return rendering && entity != null && entity == subject;
    }

    /** Draws the selfie of {@code entity}, filling the rectangle; false if there is none yet. */
    public static boolean draw(DrawContext ctx, Entity entity, int x, int y, int w, int h) {
        if (!active() || subject != entity || picture == null || !pictureOf) {
            return false;
        }
        PhoneLens.drawTexture(ctx, picture.getColorAttachment(), picture.textureWidth, picture.textureHeight, x, y, w, h,
                true, true);
        return true;
    }

    /** Where the phone is, looking back at the face: as the player's front camera, for any entity. */
    public static SelfieCamera.View place(Entity entity, float tickDelta) {
        float yaw = entity instanceof LivingEntity living
                ? MathHelper.lerpAngleDegrees(tickDelta, living.prevHeadYaw, living.headYaw) : entity.getYaw(tickDelta);
        Vec3d eye = entity.getCameraPosVec(tickDelta).add(0, -eyeDrop, 0);
        Vec3d look = Vec3d.fromPolar(0, yaw);
        Vec3d right = Vec3d.fromPolar(0.0F, yaw + 90.0F);
        Vec3d phone = eye.add(look.multiply(REACH)).add(right.multiply(SIDE)).add(0, RAISE, 0);
        BlockHitResult hit = entity.getWorld().raycast(new RaycastContext(eye, phone, RaycastContext.ShapeType.VISUAL,
                RaycastContext.FluidHandling.NONE, entity));
        if (hit.getType() != HitResult.Type.MISS) {
            Vec3d toPhone = phone.subtract(eye);
            phone = eye.add(toPhone.normalize().multiply(Math.max(0.2, hit.getPos().distanceTo(eye) - WALL_MARGIN)));
        }
        Vec3d toFace = eye.add(0, -AIM_DROP, 0).subtract(phone);
        double horizontal = Math.sqrt(toFace.x * toFace.x + toFace.z * toFace.z);
        float viewYaw = (float) (MathHelper.atan2(toFace.z, toFace.x) * (180.0 / Math.PI)) - 90.0F;
        float viewPitch = (float) -(MathHelper.atan2(toFace.y, horizontal) * (180.0 / Math.PI));
        return new SelfieCamera.View(phone, viewYaw, viewPitch);
    }

    // ---- called from GameRenderer, before the game's own drawing of the world ----

    public static void beforeWorld(RenderTickCounter tickCounter) {
        long now = Util.getMeasuringTimeMs();
        MinecraftClient client = MinecraftClient.getInstance();
        if (!active() || client.world == null || client.player == null || subject.getWorld() != client.world) {
            if (now - lastActiveAt > FREE_AFTER_MS && picture != null) {
                picture.delete();
                picture = null;
            }
            return;
        }
        lastActiveAt = now;
        if (picture != null && pictureOf && now - lastFrameAt < FRAME_MS) {
            return;
        }
        lastFrameAt = now;
        Framebuffer main = client.getFramebuffer();
        if (picture == null) {
            picture = new SimpleFramebuffer(main.textureWidth, main.textureHeight, true, MinecraftClient.IS_SYSTEM_MAC);
            picture.setClearColor(0, 0, 0, 1);
        } else if (picture.textureWidth != main.textureWidth || picture.textureHeight != main.textureHeight) {
            picture.resize(main.textureWidth, main.textureHeight, MinecraftClient.IS_SYSTEM_MAC);
        }
        GameRenderer renderer = client.gameRenderer;
        GameRendererAccessor state = (GameRendererAccessor) renderer;
        boolean hand = state.blockphone$renderHand();
        boolean outline = state.blockphone$blockOutlineEnabled();
        Perspective perspective = client.options.getPerspective();
        Entity camera = client.cameraEntity;
        rendering = true;
        try {
            ((MinecraftClientAccessor) client).blockphone$setFramebuffer(picture);
            picture.beginWrite(true);
            client.cameraEntity = subject;
            client.options.setPerspective(Perspective.THIRD_PERSON_FRONT);
            renderer.setRenderHand(false);
            renderer.setBlockOutlineEnabled(false);
            renderer.renderWorld(tickCounter);
            pictureOf = true;
        } finally {
            client.cameraEntity = camera;
            client.options.setPerspective(perspective);
            renderer.setRenderHand(hand);
            renderer.setBlockOutlineEnabled(outline);
            ((MinecraftClientAccessor) client).blockphone$setFramebuffer(main);
            rendering = false;
            main.beginWrite(true);
        }
    }
}
