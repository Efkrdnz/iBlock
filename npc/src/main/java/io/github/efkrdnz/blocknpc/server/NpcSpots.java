package io.github.efkrdnz.blocknpc.server;

import net.minecraft.entity.Entity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

/** Finds places for an NPC to stand around a player. */
final class NpcSpots {
    private static final double[] PHOTO_DISTANCES = {3.5, 3, 4.5, 2.5};
    private static final int[] PHOTO_TURNS = {0, 25, -25, 50, -50, 90, -90, 135, -135, 180};
    private static final double[] NEAR_DISTANCES = {3, 2, 4};
    private static final int[] NEAR_TURNS = {40, -40, 80, -80, 0, 120, -120, 180};

    private NpcSpots() {
    }

    /** The way to face to look from one place to another. */
    static float yaw(Vec3d from, Vec3d to) {
        return (float) (MathHelper.atan2(to.z - from.z, to.x - from.x) * MathHelper.DEGREES_PER_RADIAN) - 90;
    }

    /** A few blocks from the player, in view if possible. */
    @Nullable
    static Vec3d near(ServerPlayerEntity player) {
        return find(player, NEAR_DISTANCES, NEAR_TURNS);
    }

    /** Where to take a photo of the player from: in front of them, seeing their face, if there is room. */
    @Nullable
    static Vec3d inFront(ServerPlayerEntity player) {
        return find(player, PHOTO_DISTANCES, PHOTO_TURNS);
    }

    @Nullable
    private static Vec3d find(ServerPlayerEntity player, double[] distances, int[] turns) {
        for (int turn : turns) {
            for (double distance : distances) {
                Vec3d at = player.getPos().add(Vec3d.fromPolar(0, player.getYaw() + turn).multiply(distance));
                if (!shown(player, at)) {
                    continue;
                }
                Vec3d floor = floor(player.getWorld(), at);
                if (floor != null && sees(player, floor)) {
                    return floor;
                }
            }
        }
        return null;
    }

    /**
     * Whether the player's game has this chunk by now. An entity put in one it is still waiting for
     * stays invisible to it until the player walks on.
     */
    private static boolean shown(ServerPlayerEntity player, Vec3d at) {
        ChunkPos chunk = new ChunkPos(BlockPos.ofFloored(at));
        return player.getChunkFilter().isWithinDistance(chunk.x, chunk.z)
                && !player.networkHandler.chunkDataSender.isInNextBatch(chunk.toLong());
    }

    /** The floor at most two blocks above or three below {@code at}, with room to stand on it. */
    @Nullable
    private static Vec3d floor(World world, Vec3d at) {
        // A chunk that is only just loading (someone teleported, say) would lose the entity put in it.
        if (world instanceof ServerWorld server && !server.shouldTickEntity(BlockPos.ofFloored(at))) {
            return null;
        }
        for (int dy : new int[]{0, 1, -1, 2, -2, -3}) {
            BlockPos pos = BlockPos.ofFloored(at.x, at.y + dy, at.z);
            BlockPos below = pos.down();
            if (!world.getBlockState(below).isSideSolidFullSquare(world, below, Direction.UP)
                    || !world.getFluidState(pos).isEmpty()) {
                continue;
            }
            Vec3d floor = new Vec3d(at.x, pos.getY(), at.z);
            if (world.isSpaceEmpty(new Box(floor.x - 0.3, floor.y, floor.z - 0.3, floor.x + 0.3, floor.y + 1.8, floor.z + 0.3))) {
                return floor;
            }
        }
        return null;
    }

    private static boolean sees(Entity player, Vec3d floor) {
        return player.getWorld().raycast(new RaycastContext(floor.add(0, 1.62, 0), player.getEyePos(),
                RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, player)).getType() == HitResult.Type.MISS;
    }
}
