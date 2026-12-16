package io.github.efkrdnz.blockphone.light;

import io.github.efkrdnz.blockphone.BlockPhone;
import io.github.efkrdnz.blockphone.item.PhoneItems;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents;
import net.fabricmc.fabric.api.gamerule.v1.GameRuleFactory;
import net.fabricmc.fabric.api.gamerule.v1.GameRuleRegistry;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.LightBlock;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameRules;
import org.jetbrains.annotations.Nullable;

/**
 * The phone's flashlight and camera flash, done with vanilla's invisible light blocks: the
 * server puts them where the phone shines (at the player's head and where they look) and takes
 * them away again as they move, so the light follows the player and nothing is left behind.
 * Only air, and still water (as a waterlogged light), is ever replaced, and a light block is
 * only ever removed if this placed it.
 *
 * <p>Every light placed is also written to a {@link LightRecord} saved with the world, so that
 * lights left by a crash are found and removed when their chunk is next loaded.
 *
 * <p>Server owners can turn it all off with {@code /gamerule blockphoneLights false}.
 */
public final class PhoneLights {
    /** How far the flashlight reaches, in blocks. */
    private static final double RANGE = 32;
    /** The light around the phone itself while the flashlight is on (a flash is 15). */
    private static final int GLOW = 10;
    private static final int MAX_FLASH_TICKS = 20;
    /**
     * A steady flashlight is moved at most this often, in ticks. Each move makes the game
     * work out the light around two blocks again, so with many players this keeps it cheap;
     * a flash, or switching on or off, is seen to at once.
     */
    private static final int INTERVAL = 3;
    /** How often lights left from before (a crash) are looked for in loaded chunks. */
    private static final int LEFTOVER_INTERVAL = 20;

    public static final GameRules.Key<GameRules.BooleanRule> ENABLED = GameRuleRegistry.register(
            "blockphoneLights", GameRules.Category.PLAYER, GameRuleFactory.createBooleanRule(true));

    /** Client to server: whether the flashlight is on, and a flash to fire for so many ticks (0 for none). */
    public record SetLight(boolean torch, int flashTicks) implements CustomPayload {
        public static final Id<SetLight> ID = new Id<>(BlockPhone.id("light"));
        public static final PacketCodec<RegistryByteBuf, SetLight> CODEC = PacketCodec.tuple(
                PacketCodecs.BOOL, SetLight::torch,
                PacketCodecs.VAR_INT, SetLight::flashTicks,
                SetLight::new);

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    private static final class State {
        boolean torch;
        int flashUntil;
        /** Set when the player switches something, so the next tick updates at once. */
        boolean changed = true;
        @Nullable
        ServerWorld world;
        /** The light blocks this placed, and their levels. */
        final Map<BlockPos, Integer> placed = new HashMap<>();
        /** Where the beam and the light half way to it are, kept while the player looks about a little. */
        @Nullable
        BlockPos beam;
        @Nullable
        BlockPos middle;
    }

    private static final Map<UUID, State> STATES = new HashMap<>();
    /** Lights in each world's record that no player owns: left from before the server started. */
    private static final Map<ServerWorld, Set<BlockPos>> LEFTOVERS = new IdentityHashMap<>();

    private PhoneLights() {
    }

    public static void register() {
        PayloadTypeRegistry.playC2S().register(SetLight.ID, SetLight.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(SetLight.ID, (payload, context) -> {
            ServerPlayerEntity player = context.player();
            State state = STATES.computeIfAbsent(player.getUuid(), id -> new State());
            state.torch = payload.torch();
            state.changed = true;
            int flash = MathHelper.clamp(payload.flashTicks(), 0, MAX_FLASH_TICKS);
            if (flash > 0) {
                state.flashUntil = player.server.getTicks() + flash;
            }
        });
        ServerWorldEvents.LOAD.register((server, world) -> {
            Set<BlockPos> leftover = new HashSet<>(LightRecord.of(world).lights.keySet());
            if (!leftover.isEmpty()) {
                BlockPhone.LOGGER.info("Removing {} phone light(s) left in {} from last time", leftover.size(),
                        world.getRegistryKey().getValue());
                LEFTOVERS.put(world, leftover);
            }
        });
        ServerWorldEvents.UNLOAD.register((server, world) -> LEFTOVERS.remove(world));
        ServerTickEvents.END_SERVER_TICK.register(PhoneLights::tick);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            State state = STATES.remove(handler.player.getUuid());
            if (state != null) {
                clear(state);
            }
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            STATES.values().forEach(PhoneLights::clear);
            STATES.clear();
        });
    }

    private static void tick(MinecraftServer server) {
        int now = server.getTicks();
        Iterator<Map.Entry<UUID, State>> it = STATES.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, State> entry = it.next();
            State state = entry.getValue();
            ServerPlayerEntity player = server.getPlayerManager().getPlayer(entry.getKey());
            ServerWorld world = player == null ? null : player.getServerWorld();
            if (state.world != world) {
                clear(state);
                state.world = world;
                state.changed = true;
            }
            boolean flashing = now < state.flashUntil;
            // Spread players over the ticks rather than all moving their lights on the same one.
            boolean due = state.changed || flashing || !state.placed.isEmpty() && !state.torch
                    || Math.floorMod(now + entry.getKey().hashCode(), INTERVAL) == 0;
            if (world != null && due) {
                state.changed = false;
                update(world, state, wanted(player, state, now));
            }
            if (player == null || (!state.torch && state.placed.isEmpty() && !flashing)) {
                it.remove();
            }
        }
        if (now % LEFTOVER_INTERVAL == 0) {
            removeLeftovers();
        }
    }

    /** Where light should be for this player now, and how bright. */
    private static Map<BlockPos, Integer> wanted(ServerPlayerEntity player, State state, int now) {
        boolean flash = now < state.flashUntil;
        boolean torch = state.torch && player.getInventory().contains(stack -> stack.isOf(PhoneItems.PHONE));
        if ((!torch && !flash) || player.isSpectator() || !player.isAlive()
                || !player.getServerWorld().getGameRules().getBoolean(ENABLED)) {
            state.beam = null;
            state.middle = null;
            return Map.of();
        }
        Map<BlockPos, Integer> want = new HashMap<>();
        Vec3d eye = player.getEyePos();
        want.put(BlockPos.ofFloored(eye), flash ? 15 : GLOW);
        HitResult hit = player.raycast(RANGE, 1.0F, false);
        if (hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK) {
            BlockPos spot = steady(state.beam, block.getBlockPos().offset(block.getSide()), 1, state);
            state.beam = spot;
            double distance = Math.sqrt(spot.getSquaredDistance(eye));
            // Further away, the beam is a little dimmer, as a real one spreads out.
            want.merge(spot, flash ? 15 : MathHelper.clamp(15 - (int) (distance / 6), 11, 15), Math::max);
            if (distance > 12) {
                // Light the way there too.
                BlockPos middle = steady(state.middle, BlockPos.ofFloored(eye.lerp(Vec3d.ofCenter(spot), 0.5)), 2, state);
                state.middle = middle;
                want.merge(middle, 11, Math::max);
            } else {
                state.middle = null;
            }
        } else {
            state.beam = null;
            state.middle = null;
        }
        return want;
    }

    /**
     * Keeps a light where it is while the place it should be is still within {@code slack}
     * blocks of it, so small movements of the head do not move it every time.
     */
    private static BlockPos steady(@Nullable BlockPos old, BlockPos wanted, int slack, State state) {
        if (old != null && state.placed.containsKey(old)
                && Math.abs(old.getX() - wanted.getX()) <= slack
                && Math.abs(old.getY() - wanted.getY()) <= slack
                && Math.abs(old.getZ() - wanted.getZ()) <= slack) {
            return old;
        }
        return wanted;
    }

    private static void update(ServerWorld world, State state, Map<BlockPos, Integer> want) {
        LightRecord record = LightRecord.of(world);
        Iterator<Map.Entry<BlockPos, Integer>> placed = state.placed.entrySet().iterator();
        while (placed.hasNext()) {
            Map.Entry<BlockPos, Integer> entry = placed.next();
            if (!want.containsKey(entry.getKey())) {
                remove(world, entry.getKey(), record);
                placed.remove();
            }
        }
        Set<BlockPos> leftover = LEFTOVERS.get(world);
        for (Map.Entry<BlockPos, Integer> entry : want.entrySet()) {
            BlockPos pos = entry.getKey();
            int level = entry.getValue();
            if (!world.isChunkLoaded(pos) || world.isOutOfHeightLimit(pos)) {
                continue;
            }
            BlockState current = world.getBlockState(pos);
            Integer ours = state.placed.get(pos);
            if (ours == null && leftover != null && current.isOf(Blocks.LIGHT) && leftover.remove(pos)) {
                ours = current.get(LightBlock.LEVEL_15); // One of ours from before: take it back.
                state.placed.put(pos, ours);
            }
            if (ours != null) {
                if (!current.isOf(Blocks.LIGHT)) {
                    state.placed.remove(pos); // Something replaced it: no longer ours.
                    record.remove(pos);
                } else if (ours != level) {
                    world.setBlockState(pos, current.with(LightBlock.LEVEL_15, level), Block.NOTIFY_ALL);
                    state.placed.put(pos, level);
                    record.put(pos, level);
                }
                continue;
            }
            boolean water = current.isOf(Blocks.WATER) && current.getFluidState().isStill();
            if (current.isAir() || water) {
                world.setBlockState(pos, Blocks.LIGHT.getDefaultState().with(LightBlock.LEVEL_15, level)
                        .with(LightBlock.WATERLOGGED, water), Block.NOTIFY_ALL);
                state.placed.put(pos, level);
                record.put(pos, level);
            }
        }
    }

    /** Removes lights left from before the server started, in chunks that are loaded now. */
    private static void removeLeftovers() {
        Iterator<Map.Entry<ServerWorld, Set<BlockPos>>> worlds = LEFTOVERS.entrySet().iterator();
        while (worlds.hasNext()) {
            Map.Entry<ServerWorld, Set<BlockPos>> entry = worlds.next();
            ServerWorld world = entry.getKey();
            LightRecord record = LightRecord.of(world);
            Iterator<BlockPos> it = entry.getValue().iterator();
            while (it.hasNext()) {
                BlockPos pos = it.next();
                if (!world.isChunkLoaded(pos)) {
                    continue; // Kept, and removed once a player comes near.
                }
                BlockState current = world.getBlockState(pos);
                Integer level = record.lights.get(pos);
                // Only if it is still the light that was placed, not one a player has put there since.
                if (current.isOf(Blocks.LIGHT) && level != null && current.get(LightBlock.LEVEL_15) == level) {
                    remove(world, pos, record);
                } else {
                    record.remove(pos);
                }
                it.remove();
            }
            if (entry.getValue().isEmpty()) {
                worlds.remove();
            }
        }
    }

    /** Takes away every light this placed for one player. */
    private static void clear(State state) {
        if (state.world != null) {
            LightRecord record = LightRecord.of(state.world);
            for (BlockPos pos : state.placed.keySet()) {
                remove(state.world, pos, record);
            }
        }
        state.placed.clear();
        state.beam = null;
        state.middle = null;
    }

    /**
     * Takes a light block away, leaving water if it had filled with water. A light in a chunk
     * that is not loaded stays in the record, to be removed when it next loads.
     */
    private static void remove(ServerWorld world, BlockPos pos, LightRecord record) {
        if (!world.isChunkLoaded(pos)) {
            LEFTOVERS.computeIfAbsent(world, w -> new HashSet<>()).add(pos.toImmutable());
            return;
        }
        BlockState current = world.getBlockState(pos);
        if (current.isOf(Blocks.LIGHT)) {
            world.setBlockState(pos, current.get(LightBlock.WATERLOGGED) ? Blocks.WATER.getDefaultState()
                    : Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL);
        }
        record.remove(pos);
    }
}
