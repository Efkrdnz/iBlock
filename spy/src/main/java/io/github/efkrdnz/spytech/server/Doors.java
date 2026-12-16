package io.github.efkrdnz.spytech.server;

import io.github.efkrdnz.blocktech.server.TechData;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.FenceGateBlock;
import net.minecraft.block.TrapdoorBlock;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.ChunkSectionPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.WorldChunk;
import net.minecraft.world.event.GameEvent;
import org.jetbrains.annotations.Nullable;

/**
 * Doors, trapdoors and fence gates, iron ones included: GhostNet can open and close them from
 * a distance, and lock them as they are for a while, so buttons, levers and hands do nothing.
 * They belong to nobody. Locks are forgotten when the server stops.
 */
public final class Doors {
    /** The owner of every door: nobody, so anyone can hack any door. */
    public static final UUID NOBODY = new UUID(0, 0);
    private static final String PREFIX = "door|";
    /** At most this many doors are listed by a scan, the nearest first. */
    private static final int MOST = 16;
    /** Locked doors: id → how they are held. */
    private static final Map<String, Lock> locks = new HashMap<>();

    private record Lock(boolean open, long until) {
    }

    private Doors() {
    }

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(Doors::tick);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> locks.clear());
    }

    public static boolean hackable(BlockState state) {
        Block block = state.getBlock();
        return block instanceof DoorBlock || block instanceof TrapdoorBlock || block instanceof FenceGateBlock;
    }

    /** The block a door is known by: its lower half for a door. */
    public static BlockPos base(BlockState state, BlockPos pos) {
        return state.getBlock() instanceof DoorBlock && state.get(DoorBlock.HALF) == DoubleBlockHalf.UPPER ? pos.down() : pos;
    }

    public static String id(World world, BlockPos pos) {
        return PREFIX + TechData.id(world.getRegistryKey(), pos);
    }

    /** "door", "trapdoor" or "gate". */
    public static String shape(BlockState state) {
        Block block = state.getBlock();
        return block instanceof DoorBlock ? "door" : block instanceof TrapdoorBlock ? "trapdoor" : "gate";
    }

    public static boolean isOpen(BlockState state) {
        return state.contains(net.minecraft.state.property.Properties.OPEN) && state.get(net.minecraft.state.property.Properties.OPEN);
    }

    /** Finds a loaded door by id, or null. */
    @Nullable
    public static Targets.Target find(MinecraftServer server, String id) {
        if (!id.startsWith(PREFIX)) {
            return null;
        }
        String[] parts = id.substring(PREFIX.length()).split("\\|");
        if (parts.length != 4) {
            return null;
        }
        ServerWorld world;
        BlockPos pos;
        try {
            Identifier dim = Identifier.tryParse(parts[0]);
            world = dim == null ? null : server.getWorld(RegistryKey.of(RegistryKeys.WORLD, dim));
            pos = new BlockPos(Integer.parseInt(parts[1]), Integer.parseInt(parts[2]), Integer.parseInt(parts[3]));
        } catch (NumberFormatException e) {
            return null;
        }
        if (world == null || !world.isChunkLoaded(ChunkPos.toLong(pos.getX() >> 4, pos.getZ() >> 4))) {
            return null;
        }
        BlockState state = world.getBlockState(pos);
        if (!hackable(state) || !base(state, pos).equals(pos)) {
            return null;
        }
        return new Targets.Target(Targets.DOOR, id, world, Vec3d.ofCenter(pos), pos, NOBODY,
                state.getBlock().getTranslationKey(), null);
    }

    /** The doors within {@code range} of {@code from}, nearest first, at most {@link #MOST}. */
    public static List<BlockPos> near(ServerWorld world, Vec3d from, double range) {
        List<BlockPos> found = new ArrayList<>();
        int r = (int) Math.ceil(range);
        BlockPos center = BlockPos.ofFloored(from);
        int minY = Math.max(world.getBottomY(), center.getY() - r);
        int maxY = Math.min(world.getTopY() - 1, center.getY() + r);
        BlockPos.Mutable at = new BlockPos.Mutable();
        for (int cx = (center.getX() - r) >> 4; cx <= (center.getX() + r) >> 4; cx++) {
            for (int cz = (center.getZ() - r) >> 4; cz <= (center.getZ() + r) >> 4; cz++) {
                if (!world.isChunkLoaded(cx, cz)) {
                    continue;
                }
                WorldChunk chunk = world.getChunk(cx, cz);
                for (int sy = minY >> 4; sy <= maxY >> 4; sy++) {
                    int index = world.sectionCoordToIndex(sy);
                    if (index < 0 || index >= chunk.getSectionArray().length) {
                        continue;
                    }
                    ChunkSection section = chunk.getSectionArray()[index];
                    // Most sections hold no door at all: skip them without looking at each block.
                    if (section.isEmpty() || !section.hasAny(Doors::hackable)) {
                        continue;
                    }
                    for (int y = 0; y < 16; y++) {
                        int wy = ChunkSectionPos.getBlockCoord(sy) + y;
                        if (wy < minY || wy > maxY) {
                            continue;
                        }
                        for (int z = 0; z < 16; z++) {
                            for (int x = 0; x < 16; x++) {
                                BlockState state = section.getBlockState(x, y, z);
                                if (!hackable(state)) {
                                    continue;
                                }
                                at.set((cx << 4) + x, wy, (cz << 4) + z);
                                if (base(state, at).equals(at) && Vec3d.ofCenter(at).squaredDistanceTo(from) <= range * range) {
                                    found.add(at.toImmutable());
                                }
                            }
                        }
                    }
                }
            }
        }
        found.sort(Comparator.comparingDouble(pos -> Vec3d.ofCenter(pos).squaredDistanceTo(from)));
        return found.size() > MOST ? new ArrayList<>(found.subList(0, MOST)) : found;
    }

    /** Opens or closes the door, with its sound. A lock on it now holds it this way. */
    public static void set(Targets.Target target, boolean open) {
        Lock lock = locks.get(target.id());
        if (lock != null) {
            locks.put(target.id(), new Lock(open, lock.until()));
        }
        swing(target.world(), target.block(), open);
    }

    /** Holds the door as it is now, for {@code minutes}. */
    public static void lock(Targets.Target target, double minutes) {
        BlockState state = target.world().getBlockState(target.block());
        locks.put(target.id(), new Lock(isOpen(state), System.currentTimeMillis() + (long) (minutes * 60_000)));
        target.world().playSound(null, target.block(), SoundEvents.BLOCK_IRON_TRAPDOOR_CLOSE, SoundCategory.BLOCKS, 0.6f, 0.6f);
    }

    public static void unlock(String id) {
        locks.remove(id);
    }

    /** Seconds left on a lock, or 0. */
    public static int lockSeconds(String id) {
        Lock lock = locks.get(id);
        return lock == null ? 0 : (int) Math.max(0, Math.ceil((lock.until() - System.currentTimeMillis()) / 1000.0));
    }

    private static void swing(ServerWorld world, BlockPos pos, boolean open) {
        BlockState state = world.getBlockState(pos);
        if (!hackable(state) || isOpen(state) == open) {
            return;
        }
        if (state.getBlock() instanceof DoorBlock door) {
            door.setOpen(null, world, state, pos, open);
            return;
        }
        world.setBlockState(pos, state.with(net.minecraft.state.property.Properties.OPEN, open), Block.NOTIFY_LISTENERS);
        SoundEvent sound;
        if (state.getBlock() instanceof FenceGateBlock) {
            sound = open ? SoundEvents.BLOCK_FENCE_GATE_OPEN : SoundEvents.BLOCK_FENCE_GATE_CLOSE;
        } else if (state.isOf(Blocks.IRON_TRAPDOOR)) {
            sound = open ? SoundEvents.BLOCK_IRON_TRAPDOOR_OPEN : SoundEvents.BLOCK_IRON_TRAPDOOR_CLOSE;
        } else {
            sound = open ? SoundEvents.BLOCK_WOODEN_TRAPDOOR_OPEN : SoundEvents.BLOCK_WOODEN_TRAPDOOR_CLOSE;
        }
        world.playSound(null, pos, sound, SoundCategory.BLOCKS, 1, world.random.nextFloat() * 0.1f + 0.9f);
        world.emitGameEvent(null, open ? GameEvent.BLOCK_OPEN : GameEvent.BLOCK_CLOSE, pos);
    }

    /** Puts locked doors back the way they were held, whatever opened or closed them. */
    private static void tick(MinecraftServer server) {
        if (locks.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<String, Lock>> it = locks.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, Lock> entry = it.next();
            if (entry.getValue().until() <= now) {
                it.remove();
                continue;
            }
            Targets.Target door = find(server, entry.getKey());
            if (door == null) {
                // Broken, or too far to be loaded: a broken door forgets its lock.
                if (!loaded(server, entry.getKey())) {
                    continue;
                }
                it.remove();
                continue;
            }
            if (isOpen(door.world().getBlockState(door.block())) != entry.getValue().open()) {
                swing(door.world(), door.block(), entry.getValue().open());
            }
        }
    }

    private static boolean loaded(MinecraftServer server, String id) {
        String[] parts = id.substring(PREFIX.length()).split("\\|");
        Identifier dim = Identifier.tryParse(parts[0]);
        ServerWorld world = dim == null ? null : server.getWorld(RegistryKey.of(RegistryKeys.WORLD, dim));
        if (world == null) {
            return false;
        }
        int x = Integer.parseInt(parts[1]);
        int z = Integer.parseInt(parts[3]);
        return world.isChunkLoaded(ChunkPos.toLong(x >> 4, z >> 4));
    }
}
