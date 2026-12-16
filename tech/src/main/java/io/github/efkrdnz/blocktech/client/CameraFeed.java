package io.github.efkrdnz.blocktech.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import org.jetbrains.annotations.Nullable;

/**
 * What the game view is showing while a camera feed is open: the world is drawn from the
 * camera's lens instead of the player's eyes. The view follows a stand-in entity that only
 * exists on this client, so the hand and hotbar step aside and (with WorldRendererMixin) the
 * player's own body shows up if they walk into the shot.
 */
public final class CameraFeed {
    /** The camera being watched, or null when the game shows the player's own view. */
    @Nullable
    private static BlockPos watching;
    private static Vec3d lens = Vec3d.ZERO;
    private static float yaw;
    private static float pitch;
    private static float zoom = 1;
    @Nullable
    private static Entity eye;
    /** The pet whose MinePro is being watched, when the feed follows an entity. */
    @Nullable
    private static Entity following;
    /** What the feed is pointed at, such as a maid on a video call: drawn as usual. */
    @Nullable
    private static Entity subject;
    private static boolean hudWasHidden;

    private CameraFeed() {
    }

    public static boolean active() {
        return watching != null || following != null || subject != null;
    }

    @Nullable
    public static Entity following() {
        return following;
    }

    /** Where a MinePro on this pet sits: on top of its head, a little forward. */
    public static Vec3d petLens(Entity pet, float tickDelta) {
        float yaw = petYaw(pet, tickDelta);
        Vec3d forward = Vec3d.fromPolar(0, yaw);
        return pet.getLerpedPos(tickDelta)
                .add(0, pet.getStandingEyeHeight() + Math.max(0.25, pet.getHeight() * 0.25), 0)
                .add(forward.multiply(pet.getWidth() * 0.6));
    }

    public static float petYaw(Entity pet, float tickDelta) {
        return pet instanceof net.minecraft.entity.LivingEntity living
                ? net.minecraft.util.math.MathHelper.lerpAngleDegrees(tickDelta, living.prevHeadYaw, living.headYaw)
                : pet.getYaw(tickDelta);
    }

    /** Shows the world from the MinePro on this pet, moving with it. Call every frame. */
    public static void follow(Entity pet, float lensZoom) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null || client.player == null || pet.isRemoved()) {
            stop();
            return;
        }
        Vec3d lens = petLens(pet, 1);
        show(null, lens, petYaw(pet, 1), pet.getPitch(), lensZoom);
        following = pet;
    }

    /**
     * Shows the world from this point, moving with this entity, which isn't drawn (the lens
     * would be inside it). Call every frame.
     */
    public static void followAt(Entity entity, Vec3d lensPos, float lensYaw, float lensPitch, float lensZoom) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null || client.player == null || entity.isRemoved()) {
            stop();
            return;
        }
        show(null, lensPos, lensYaw, lensPitch, lensZoom);
        following = entity;
    }

    /**
     * Shows the world from a free-standing lens pointed at {@code subject}, which stays in
     * the picture (a video call: the phone held up in front of someone). Call every frame.
     */
    public static void look(Entity subject, Vec3d lensPos, float lensYaw, float lensPitch, float lensZoom) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null || client.player == null || subject.isRemoved()) {
            stop();
            return;
        }
        show(null, lensPos, lensYaw, lensPitch, lensZoom);
        CameraFeed.subject = subject;
    }

    @Nullable
    public static BlockPos watching() {
        return watching;
    }

    public static Vec3d lens() {
        return lens;
    }

    public static float yaw() {
        return yaw;
    }

    public static float pitch() {
        return pitch;
    }

    public static float zoom() {
        return zoom;
    }

    /** Shows the world from this camera. Call every frame the feed is up. */
    public static void show(@Nullable BlockPos camera, Vec3d lensPos, float lensYaw, float lensPitch, float lensZoom) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null || client.player == null) {
            stop();
            return;
        }
        if (!active()) {
            hudWasHidden = client.options.hudHidden;
        }
        following = null;
        subject = null;
        if (eye == null || eye.getWorld() != client.world) {
            eye = EntityType.MARKER.create(client.world);
        }
        watching = camera;
        lens = lensPos;
        yaw = lensYaw;
        pitch = lensPitch;
        zoom = lensZoom;
        // Keeps chunk culling and sound centred on the camera; the exact pose is set by CameraMixin.
        eye.setPosition(lensPos);
        eye.prevX = lensPos.x;
        eye.prevY = lensPos.y;
        eye.prevZ = lensPos.z;
        eye.setYaw(lensYaw);
        eye.setPitch(lensPitch);
        eye.prevYaw = lensYaw;
        eye.prevPitch = lensPitch;
        // Hides the hand, the hotbar and the crosshair.
        client.options.hudHidden = true;
        client.gameRenderer.setBlockOutlineEnabled(false);
        if (client.getCameraEntity() != eye) {
            client.setCameraEntity(eye);
        }
    }

    /** Back to the player's own eyes. Safe to call when no feed is up. */
    public static void stop() {
        if (!active()) {
            return;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        watching = null;
        following = null;
        subject = null;
        zoom = 1;
        client.options.hudHidden = hudWasHidden;
        client.gameRenderer.setBlockOutlineEnabled(true);
        if (client.player != null && client.getCameraEntity() == eye) {
            client.setCameraEntity(client.player);
        }
        eye = null;
    }

    /** Puts the view back if the feed screen went away without saying so. */
    static void tick(MinecraftClient client) {
        if (active() && !(client.currentScreen instanceof FeedHost)) {
            stop();
        }
    }
}
