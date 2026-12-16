package io.github.efkrdnz.spytech.server;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.github.efkrdnz.spytech.item.SpyItems;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.block.AbstractFireBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LightningEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/**
 * Satellite strikes. Someone carrying a Satellite Uplink picks a spot on GhostNet's map; a red
 * ring and a beam mark it for a few seconds, everyone near is warned, then the blast carves a
 * round crater, scorches it and hurts whoever is still inside.
 */
public final class Strikes {
    private static final DustParticleEffect RING = new DustParticleEffect(new Vector3f(0.95f, 0.18f, 0.15f), 1.6f);
    private static final DustParticleEffect BEAM = new DustParticleEffect(new Vector3f(1f, 0.35f, 0.3f), 1.2f);
    /** How far beyond the blast people are warned, in blocks. */
    private static final int WARN_MARGIN = 32;
    /** How far away the ring and beam are drawn, in blocks. */
    private static final int VISIBLE = 256;

    /** A strike on its way. */
    public static final class Strike {
        final UUID by;
        final ServerWorld world;
        final int x;
        final int z;
        public final int radius;
        final int warnTicks;
        int age;
        /** Heights of the ground around the ring, so it sits on the terrain. */
        final int[] ringY;

        Strike(UUID by, ServerWorld world, int x, int z, int radius, int warnTicks) {
            this.by = by;
            this.world = world;
            this.x = x;
            this.z = z;
            this.radius = radius;
            this.warnTicks = warnTicks;
            this.ringY = new int[ringPoints(radius)];
            for (int i = 0; i < ringY.length; i++) {
                double a = Math.PI * 2 * i / ringY.length;
                ringY[i] = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES,
                        MathHelper.floor(x + 0.5 + Math.cos(a) * radius), MathHelper.floor(z + 0.5 + Math.sin(a) * radius));
            }
        }

        public int ticksLeft() {
            return warnTicks - age;
        }
    }

    private static final List<Strike> pending = new ArrayList<>();
    private static final Map<UUID, Long> lastStrike = new HashMap<>();

    private Strikes() {
    }

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(Strikes::tick);
    }

    private static int ringPoints(int radius) {
        return Math.max(24, (int) (Math.PI * 2 * radius * 1.5));
    }

    /** Whether a satellite can see this world: only under an open sky. */
    public static boolean signal(ServerWorld world) {
        return world.getDimension().hasSkyLight() && !world.getDimension().hasCeiling();
    }

    /** Seconds before this player's uplink can fire again. */
    public static int waitSeconds(UUID player) {
        Long last = lastStrike.get(player);
        if (last == null) {
            return 0;
        }
        long wait = (long) (SpyConfig.get().strikeCooldownMinutes * 60_000) - (System.currentTimeMillis() - last);
        return wait <= 0 ? 0 : (int) Math.ceil(wait / 1000.0);
    }

    /** What the map needs: whether you can fire, the limits, and the phones you bugged nearby. */
    public static JsonObject status(ServerPlayerEntity player) {
        SpyConfig config = SpyConfig.get();
        ServerWorld world = player.getServerWorld();
        JsonObject out = new JsonObject();
        out.addProperty("enabled", config.satelliteStrikes);
        out.addProperty("uplink", SpyItems.carries(player, SpyItems.SATELLITE_UPLINK));
        out.addProperty("signal", signal(world));
        out.addProperty("range", config.strikeRange);
        out.addProperty("min_radius", config.strikeMinRadius);
        out.addProperty("max_radius", Math.max(config.strikeMinRadius, config.strikeMaxRadius));
        out.addProperty("wait", waitSeconds(player.getUuid()));
        out.addProperty("breaks", config.strikeBreaksBlocks);
        JsonArray bugged = new JsonArray();
        for (UUID id : SpyData.get(player.getServer()).bugs.getOrDefault(player.getUuid(), Set.of())) {
            ServerPlayerEntity other = SpyServer.player(player.getServer(), id);
            if (other != null && other.getWorld() == world) {
                JsonObject p = new JsonObject();
                p.addProperty("name", other.getGameProfile().getName());
                p.addProperty("x", other.getX());
                p.addProperty("z", other.getZ());
                bugged.add(p);
            }
        }
        out.add("bugged", bugged);
        JsonArray mine = new JsonArray();
        for (Strike strike : pending) {
            if (strike.by.equals(player.getUuid())) {
                mine.add(describe(strike));
            }
        }
        out.add("pending", mine);
        return out;
    }

    /**
     * Calls in a strike on this column, or throws {@link SpyServer.Refused}. Returns it, so the
     * caller can say when it lands.
     */
    public static Strike call(ServerPlayerEntity player, int x, int z, int radius) {
        SpyConfig config = SpyConfig.get();
        ServerWorld world = player.getServerWorld();
        if (!config.satelliteStrikes) {
            throw new SpyServer.Refused("strikes_off");
        }
        if (!SpyItems.carries(player, SpyItems.SATELLITE_UPLINK)) {
            throw new SpyServer.Refused("no_uplink");
        }
        if (!signal(world)) {
            throw new SpyServer.Refused("no_signal");
        }
        double dx = x + 0.5 - player.getX();
        double dz = z + 0.5 - player.getZ();
        if (dx * dx + dz * dz > config.strikeRange * config.strikeRange) {
            throw new SpyServer.Refused("too_far");
        }
        for (Strike strike : pending) {
            if (strike.by.equals(player.getUuid())) {
                throw new SpyServer.Refused("strike_busy");
            }
        }
        if (waitSeconds(player.getUuid()) > 0) {
            throw new SpyServer.Refused("strike_wait");
        }
        BlockPos center = new BlockPos(x, world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z), z);
        if (!world.canPlayerModifyAt(player, center)) {
            throw new SpyServer.Refused("protected");
        }
        int r = MathHelper.clamp(radius, config.strikeMinRadius, Math.max(config.strikeMinRadius, config.strikeMaxRadius));
        Strike strike = new Strike(player.getUuid(), world, x, z, r, config.ticks(config.strikeWarningSeconds));
        pending.add(strike);
        lastStrike.put(player.getUuid(), System.currentTimeMillis());
        warn(strike, player);
        sound(strike, center, SoundEvents.BLOCK_BEACON_ACTIVATE, 4f, 0.6f);
        return strike;
    }

    private static JsonObject describe(Strike strike) {
        JsonObject json = new JsonObject();
        json.addProperty("x", strike.x);
        json.addProperty("z", strike.z);
        json.addProperty("radius", strike.radius);
        json.addProperty("ticks", strike.ticksLeft());
        return json;
    }

    /** Tells everyone near the blast that it is coming. */
    private static void warn(Strike strike, ServerPlayerEntity caller) {
        double reach = strike.radius + WARN_MARGIN;
        for (ServerPlayerEntity player : strike.world.getPlayers()) {
            double dx = player.getX() - (strike.x + 0.5);
            double dz = player.getZ() - (strike.z + 0.5);
            boolean mine = player == caller;
            if (mine || dx * dx + dz * dz <= reach * reach) {
                JsonObject json = describe(strike);
                json.addProperty("mine", mine);
                Hacks.send(player, "strike_incoming", json);
            }
        }
    }

    private static void tick(MinecraftServer server) {
        if (pending.isEmpty()) {
            return;
        }
        Iterator<Strike> it = pending.iterator();
        List<Strike> landing = new ArrayList<>();
        while (it.hasNext()) {
            Strike strike = it.next();
            strike.age++;
            if (strike.age >= strike.warnTicks) {
                it.remove();
                landing.add(strike);
            } else {
                mark(strike);
            }
        }
        landing.forEach(Strikes::impact);
    }

    /** The ring on the ground and the beam from the sky, and a beep every second that speeds up. */
    private static void mark(Strike strike) {
        ServerWorld world = strike.world;
        double cx = strike.x + 0.5;
        double cz = strike.z + 0.5;
        if (strike.age % 2 == 0) {
            int n = strike.ringY.length;
            int shift = strike.age / 2;
            for (int i = 0; i < n; i += 2) {
                int k = (i + shift) % n;
                double a = Math.PI * 2 * k / n;
                particles(world, RING, cx + Math.cos(a) * strike.radius, strike.ringY[k] + 0.2, cz + Math.sin(a) * strike.radius, 1, 0, 0, 0);
            }
            int ground = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, strike.x, strike.z);
            // The beam tightens as the strike closes in.
            float closing = (float) strike.age / strike.warnTicks;
            double spread = 0.35 * (1 - closing) + 0.05;
            for (int y = 0; y < 80; y += 3) {
                particles(world, BEAM, cx, ground + y, cz, 1, spread, 1, spread);
            }
        }
        int left = strike.ticksLeft();
        int every = left > 60 ? 20 : left > 20 ? 10 : 5;
        if (left % every == 0) {
            float pitch = 0.8f + 1.0f * (1 - (float) left / strike.warnTicks);
            BlockPos at = new BlockPos(strike.x, world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, strike.x, strike.z), strike.z);
            sound(strike, at, SoundEvents.BLOCK_NOTE_BLOCK_BIT.value(), 2.5f, pitch);
        }
    }

    /** The blast: a crater, scorched ground and fire, and everyone inside hurt and thrown. */
    static void impact(Strike strike) {
        SpyConfig config = SpyConfig.get();
        ServerWorld world = strike.world;
        int r = strike.radius;
        int size = 2 * r + 5;
        int[][] tops = new int[size][size];
        int[] inside = new int[size * size];
        int count = 0;
        int highest = world.getBottomY();
        for (int dx = -r - 2; dx <= r + 2; dx++) {
            for (int dz = -r - 2; dz <= r + 2; dz++) {
                int top = surface(world, strike.x + dx, strike.z + dz);
                tops[dx + r + 2][dz + r + 2] = top;
                if (dx * dx + dz * dz <= r * r) {
                    inside[count++] = top;
                    highest = Math.max(highest, top);
                }
            }
        }
        // The ground is the middle height: houses and trees stand on it, holes dip below it.
        int[] sorted = Arrays.copyOf(inside, count);
        Arrays.sort(sorted);
        int ground = sorted[count / 2];
        double depth = Math.max(2, r * 0.6);
        long seed = MathHelper.hashCode(strike.x, ground, strike.z);

        if (config.strikeBreaksBlocks) {
            carve(world, strike, tops, ground, depth, seed);
        }
        hurt(world, strike, ground, depth, highest);
        effects(world, strike, ground);

        ServerPlayerEntity caller = SpyServer.player(world.getServer(), strike.by);
        JsonObject json = describe(strike);
        Hacks.send(caller, "strike_landed", json);
    }

    private static void carve(ServerWorld world, Strike strike, int[][] tops, int ground, double depth, long seed) {
        int r = strike.radius;
        BlockPos.Mutable pos = new BlockPos.Mutable();
        for (int dx = -r - 2; dx <= r + 2; dx++) {
            for (int dz = -r - 2; dz <= r + 2; dz++) {
                double d = Math.sqrt(dx * dx + dz * dz);
                // A ragged edge, so the crater doesn't look drawn with a compass.
                double edge = r + (noise(seed, dx, dz) - 0.5) * 1.6;
                int x = strike.x + dx;
                int z = strike.z + dz;
                int top = tops[dx + r + 2][dz + r + 2];
                if (d > edge) {
                    // Scattered fires just outside.
                    if (d < edge + 2.5 && noise(seed + 7, dx, dz) < 0.12) {
                        fire(world, pos.set(x, top + 1, z));
                    }
                    continue;
                }
                double t = d / edge;
                int depthAt = (int) Math.round(depth * Math.sqrt(Math.max(0, 1 - t * t)));
                int bottom = ground - depthAt + 1;
                for (int y = top; y >= bottom; y--) {
                    pos.set(x, y, z);
                    BlockState state = world.getBlockState(pos);
                    if (!state.isAir() && breakable(world, pos, state)) {
                        world.setBlockState(pos, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL);
                    }
                }
                // Scorch the floor, and set some of it alight.
                pos.set(x, bottom - 1, z);
                BlockState floor = world.getBlockState(pos);
                double roll = noise(seed + 3, dx, dz);
                if (floor.isOpaqueFullCube(world, pos) && !floor.hasBlockEntity() && breakable(world, pos, floor)) {
                    BlockState scorched = t < 0.45 && roll < 0.08 ? Blocks.MAGMA_BLOCK.getDefaultState()
                            : roll < 0.35 ? Blocks.BLACKSTONE.getDefaultState()
                            : roll < 0.55 ? Blocks.BASALT.getDefaultState()
                            : roll < 0.8 ? Blocks.COARSE_DIRT.getDefaultState()
                            : null;
                    if (scorched != null && t < 0.9) {
                        world.setBlockState(pos, scorched, Block.NOTIFY_ALL);
                    }
                }
                if (t > 0.35 && noise(seed + 11, dx, dz) < 0.1) {
                    fire(world, pos.set(x, bottom, z));
                }
            }
        }
    }

    /** The top block of a column that a strike can break, looking through barriers and the like. */
    private static int surface(ServerWorld world, int x, int z) {
        int y = world.getTopY(Heightmap.Type.WORLD_SURFACE, x, z) - 1;
        BlockPos.Mutable pos = new BlockPos.Mutable(x, y, z);
        while (y > world.getBottomY()) {
            BlockState state = world.getBlockState(pos.setY(y));
            if (!state.isAir() && state.getHardness(world, pos) >= 0) {
                break;
            }
            y--;
        }
        return y;
    }

    private static boolean breakable(ServerWorld world, BlockPos pos, BlockState state) {
        return state.getHardness(world, pos) >= 0 && state.getBlock().getBlastResistance() < 1_200;
    }

    private static void fire(ServerWorld world, BlockPos pos) {
        if (world.getBlockState(pos).isAir() && AbstractFireBlock.canPlaceAt(world, pos, net.minecraft.util.math.Direction.UP)) {
            world.setBlockState(pos, AbstractFireBlock.getState(world, pos), Block.NOTIFY_ALL);
        }
    }

    private static void hurt(ServerWorld world, Strike strike, int ground, double depth, int highest) {
        int r = strike.radius;
        double cx = strike.x + 0.5;
        double cz = strike.z + 0.5;
        Box area = new Box(cx - r - 1, ground - depth - 4, cz - r - 1, cx + r + 1, Math.max(highest, ground) + 12, cz + r + 1);
        @Nullable ServerPlayerEntity caller = SpyServer.player(world.getServer(), strike.by);
        float damage = (float) SpyConfig.get().strikeDamage;
        for (Entity entity : world.getOtherEntities(null, area)) {
            double dx = entity.getX() - cx;
            double dz = entity.getZ() - cz;
            double d = Math.sqrt(dx * dx + dz * dz);
            if (d > r + 1) {
                continue;
            }
            double f = 1 - 0.6 * Math.min(1, d / (r + 1));
            if (entity instanceof LivingEntity living) {
                living.damage(world.getDamageSources().explosion(null, caller), (float) (damage * f));
                living.setOnFireFor(4);
            }
            Vec3d away = d < 0.1 ? Vec3d.ZERO : new Vec3d(dx / d, 0, dz / d);
            entity.addVelocity(away.x * 1.2 * f, 0.7 * f, away.z * 1.2 * f);
            entity.velocityModified = true;
        }
    }

    private static void effects(ServerWorld world, Strike strike, int ground) {
        int r = strike.radius;
        double cx = strike.x + 0.5;
        double cz = strike.z + 0.5;
        LightningEntity bolt = EntityType.LIGHTNING_BOLT.create(world);
        if (bolt != null) {
            bolt.setCosmetic(true);
            bolt.refreshPositionAfterTeleport(cx, ground + 1, cz);
            world.spawnEntity(bolt);
        }
        particles(world, ParticleTypes.FLASH, cx, ground + 2, cz, 1, 0, 0, 0);
        particles(world, ParticleTypes.EXPLOSION_EMITTER, cx, ground + 1, cz, 1 + r / 4, r * 0.35, 1, r * 0.35);
        particles(world, ParticleTypes.EXPLOSION, cx, ground + 1, cz, 6 + r * 2, r * 0.5, 1.5, r * 0.5);
        particles(world, ParticleTypes.LARGE_SMOKE, cx, ground + 2, cz, 30 + r * 6, r * 0.5, 2, r * 0.5);
        particles(world, ParticleTypes.CAMPFIRE_COSY_SMOKE, cx, ground + 1, cz, 10 + r * 2, r * 0.4, 0.5, r * 0.4);
        particles(world, ParticleTypes.LAVA, cx, ground + 1, cz, 10 + r, r * 0.4, 0.5, r * 0.4);
        BlockPos at = new BlockPos(strike.x, ground, strike.z);
        sound(strike, at, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), 8f, 0.5f);
        sound(strike, at, SoundEvents.ENTITY_LIGHTNING_BOLT_IMPACT, 6f, 0.7f);
        sound(strike, at, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, 30f, 0.6f);
    }

    /** Particles everyone within sight distance sees, not only those within 32 blocks. */
    private static void particles(ServerWorld world, ParticleEffect effect, double x, double y, double z, int count,
                                  double dx, double dy, double dz) {
        for (ServerPlayerEntity player : world.getPlayers()) {
            if (player.squaredDistanceTo(x, y, z) < VISIBLE * VISIBLE) {
                world.spawnParticles(player, effect, true, x, y, z, count, dx, dy, dz, 0);
            }
        }
    }

    private static void sound(Strike strike, BlockPos at, SoundEvent sound, float volume, float pitch) {
        strike.world.playSound(null, at, sound, SoundCategory.BLOCKS, volume, pitch);
    }

    private static double noise(long seed, int x, int z) {
        long h = MathHelper.hashCode(x, (int) seed, z) ^ (seed * 0x9E3779B97F4A7C15L);
        h ^= h >>> 29;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 32;
        return (h & 0xFFFFFF) / (double) 0x1000000;
    }

    /** For tests: lands every pending strike right now. */
    public static void landAll() {
        List<Strike> all = new ArrayList<>(pending);
        pending.clear();
        all.forEach(Strikes::impact);
    }

    /** For tests: forgets strikes and cooldowns. */
    public static void reset() {
        pending.clear();
        lastStrike.clear();
    }

    /** For tests: forgets when this player last fired. */
    public static void forgetCooldown(UUID player) {
        lastStrike.remove(player);
    }
}
