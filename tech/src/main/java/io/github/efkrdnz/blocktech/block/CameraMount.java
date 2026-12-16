package io.github.efkrdnz.blocktech.block;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/**
 * How far a security camera can turn, which depends on where it was put: on a wall it pans
 * left and right in front of the wall; on the ceiling it turns all the way round and looks
 * down; on the floor it turns all the way round and looks ahead or up. {@code facing} is the
 * block's FACING: the way the camera points out of whatever it is fixed to.
 */
public final class CameraMount {
    /** How far a wall camera pans either side of straight out, in degrees. */
    public static final float WALL_PAN = 75;

    private CameraMount() {
    }

    public enum Kind {
        WALL, FLOOR, CEILING
    }

    public static Kind kind(Direction facing) {
        return facing == Direction.UP ? Kind.FLOOR : facing == Direction.DOWN ? Kind.CEILING : Kind.WALL;
    }

    public static float minPitch(Direction facing) {
        return switch (kind(facing)) {
            case WALL -> -35;
            case FLOOR -> -70;
            case CEILING -> 10;
        };
    }

    public static float maxPitch(Direction facing) {
        return switch (kind(facing)) {
            case WALL -> 75;
            case FLOOR -> 25;
            case CEILING -> 90;
        };
    }

    public static float clampPitch(Direction facing, float pitch) {
        return MathHelper.clamp(pitch, minPitch(facing), maxPitch(facing));
    }

    /** Yaw kept within the wall's half circle for wall cameras, any yaw otherwise. */
    public static float clampYaw(Direction facing, float yaw) {
        if (kind(facing) != Kind.WALL) {
            return MathHelper.wrapDegrees(yaw);
        }
        float base = facing.asRotation();
        float offset = MathHelper.clamp(MathHelper.wrapDegrees(yaw - base), -WALL_PAN, WALL_PAN);
        return MathHelper.wrapDegrees(base + offset);
    }

    public static float defaultYaw(Direction facing) {
        return kind(facing) == Kind.WALL ? facing.asRotation() : 0;
    }

    public static float defaultPitch(Direction facing) {
        return switch (kind(facing)) {
            case WALL -> 20;
            case FLOOR -> -5;
            case CEILING -> 50;
        };
    }

    /** Where the head turns around: the block's centre. */
    public static Vec3d pivot(BlockPos pos) {
        return Vec3d.ofCenter(pos);
    }

    /** Where the lens is, just in front of the head: the point the feed is seen from. */
    public static Vec3d lens(BlockPos pos, float yaw, float pitch) {
        return pivot(pos).add(Vec3d.fromPolar(pitch, yaw).multiply(0.32));
    }
}
