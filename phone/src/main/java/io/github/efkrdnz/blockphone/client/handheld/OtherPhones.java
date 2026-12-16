package io.github.efkrdnz.blockphone.client.handheld;

import io.github.efkrdnz.blockphone.item.PhoneItems;
import io.github.efkrdnz.blockphone.net.PhoneUpPayloads;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Arm;
import net.minecraft.util.Hand;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.client.MinecraftClient;
import io.github.efkrdnz.blockphone.client.api.PhoneAim;

/** Other players with their phone up at the face: drawn with the arm holding it raised. */
public final class OtherPhones {
    /** How far the arm is raised from hanging down, in radians: the phone at chest height. */
    private static final float ARM_PITCH = -0.8F;
    /** The arm turned in across the body, in radians. */
    private static final float ARM_IN = 0.35F;
    /** At least this far the head looks down at the phone, in radians. */
    private static final float HEAD_DOWN = 0.45F;

    private static final IntSet UP = new IntOpenHashSet();

    private OtherPhones() {
    }

    public static void init() {
        ClientPlayNetworking.registerGlobalReceiver(PhoneUpPayloads.PhoneUpState.ID, (payload, context) -> {
            if (payload.up()) {
                UP.add(payload.entityId());
            } else {
                UP.remove(payload.entityId());
            }
        });
    }

    static void clear() {
        UP.clear();
    }

    /** Whether this player is drawn holding their phone up. */
    public static boolean isUp(LivingEntity entity) {
        return entity instanceof PlayerEntity player && UP.contains(player.getId())
                && (player.getMainHandStack().isOf(PhoneItems.PHONE) || player.getOffHandStack().isOf(PhoneItems.PHONE));
    }

    /**
     * Points the arm holding the phone at what {@link PhoneAim} says they point it at: reaching
     * out straight towards it, from wherever the arm was.
     */
    public static void aim(BipedEntityModel<?> model, LivingEntity entity) {
        if (!(entity instanceof PlayerEntity player)) {
            return;
        }
        float tickDelta = MinecraftClient.getInstance().getRenderTickCounter().getTickDelta(true);
        float amount = PhoneAim.amount(player, tickDelta);
        Vec3d point = amount > 0 ? PhoneAim.point(player) : null;
        if (point == null) {
            return;
        }
        float[] rel = PhoneAim.relative(player, point, tickDelta, true);
        float yaw = MathHelper.clamp(rel[0], -60.0F, 60.0F) * MathHelper.RADIANS_PER_DEGREE;
        float pitch = MathHelper.clamp(rel[1], -50.0F, 60.0F) * MathHelper.RADIANS_PER_DEGREE;
        Arm arm = HandheldPhone.activeHand(player) == Hand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
        var part = arm == Arm.RIGHT ? model.rightArm : model.leftArm;
        // Straight out is a quarter turn up from hanging; then up or down, left or right, to the point.
        part.pitch = MathHelper.lerp(amount, part.pitch, -MathHelper.HALF_PI + pitch);
        part.yaw = MathHelper.lerp(amount, part.yaw, yaw);
        part.roll = MathHelper.lerp(amount, part.roll, 0.0F);
    }

    /** Raises the arm holding the phone in front of the chest, and tilts the head down to look at it. */
    public static void pose(BipedEntityModel<?> model, LivingEntity entity) {
        PlayerEntity player = (PlayerEntity) entity;
        Arm arm = HandheldPhone.activeHand(player) == Hand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
        boolean right = arm == Arm.RIGHT;
        var part = right ? model.rightArm : model.leftArm;
        part.pitch = ARM_PITCH;
        // Positive yaw turns an arm toward the player's right: inward for the left arm.
        part.yaw = model.head.yaw * 0.5F + (right ? -ARM_IN : ARM_IN);
        part.roll = 0.0F;
        if (model.head.pitch < HEAD_DOWN) {
            model.head.pitch = HEAD_DOWN;
            model.hat.copyTransform(model.head);
        }
    }
}
