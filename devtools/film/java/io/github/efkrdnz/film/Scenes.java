package io.github.efkrdnz.film;

import com.mojang.datafixers.util.Pair;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.tutorial.TutorialStep;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.entry.RegistryEntryList;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameRules;
import net.minecraft.world.Heightmap;
import net.minecraft.world.gen.structure.Structure;
import net.minecraft.world.gen.structure.StructureKeys;

/** Development only: the showcase world shared by every mod's clips. */
public final class Scenes {
    /** A world seed with a plains village not far from spawn. */
    public static final long SEED = Long.parseLong(System.getenv().getOrDefault("FILM_SEED", "1"));

    /** Where the street walk starts and which way it goes, once found. */
    public static volatile Vec3d streetStart;
    public static volatile int streetLength;
    public static volatile Direction streetDir = Direction.SOUTH;
    public static volatile BlockPos streetBlock;
    public static volatile BlockPos villageCenter;
    /** Columns of the village area with building blocks in them. */
    public static final java.util.Set<Long> buildings = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private Scenes() {
    }

    public static void calmRules(GameRules rules) {
        rules.get(GameRules.DO_DAYLIGHT_CYCLE).set(false, null);
        rules.get(GameRules.DO_WEATHER_CYCLE).set(false, null);
        rules.get(GameRules.ANNOUNCE_ADVANCEMENTS).set(false, null);
        rules.get(GameRules.DO_INSOMNIA).set(false, null);
        rules.get(GameRules.DO_PATROL_SPAWNING).set(false, null);
        rules.get(GameRules.DO_TRADER_SPAWNING).set(false, null);
    }

    /** Clean screen and a fixed time of day. */
    public static void setUp(long timeOfDay) {
        Film.run(() -> {
            MinecraftClient c = MinecraftClient.getInstance();
            c.getTutorialManager().setStep(TutorialStep.NONE);
            c.options.getViewDistance().setValue(8);
            c.options.getBobView().setValue(true);
        });
        Film.server(server -> {
            for (ServerWorld world : server.getWorlds()) {
                world.setTimeOfDay(timeOfDay);
                world.setWeather(1_000_000, 0, false, false);
            }
        });
    }

    /** Waits until the land around the player is loaded and drawn. */
    public static void waitForWorld() {
        Film.waitTicks(100);
        Film.waitUntil(() -> MinecraftClient.getInstance().worldRenderer.isTerrainRenderComplete(), 1200);
        Film.waitTicks(60);
        Film.waitUntil(() -> MinecraftClient.getInstance().worldRenderer.isTerrainRenderComplete(), 600);
        Film.waitTicks(20);
    }

    /** Finds a plains village near spawn and its longest straight, flat stretch of path. */
    public static BlockPos findVillage(MinecraftServer server) {
        if (villageCenter != null) {
            return villageCenter;
        }
        ServerWorld world = server.getOverworld();
        RegistryEntry<Structure> plains = world.getRegistryManager().get(RegistryKeys.STRUCTURE)
                .entryOf(StructureKeys.VILLAGE_PLAINS);
        Pair<BlockPos, RegistryEntry<Structure>> found = world.getChunkManager().getChunkGenerator()
                .locateStructure(world, RegistryEntryList.of(plains), world.getSpawnPos(), 100, false);
        if (found == null) {
            throw new IllegalStateException("No plains village near spawn for seed " + SEED);
        }
        villageCenter = found.getFirst();
        System.out.println("FILM village at " + villageCenter);
        return villageCenter;
    }

    /** Puts the player at the start of the village's longest straight street, facing down it. */
    public static void toVillageStreet(MinecraftServer server, ServerPlayerEntity player) {
        ServerWorld world = server.getOverworld();
        BlockPos center = findVillage(server);
        int radius = 64;
        for (int cx = (center.getX() - radius) >> 4; cx <= (center.getX() + radius) >> 4; cx++) {
            for (int cz = (center.getZ() - radius) >> 4; cz <= (center.getZ() + radius) >> 4; cz++) {
                world.getChunk(cx, cz);
            }
        }
        Map<Long, Integer> path = new HashMap<>();
        for (int x = center.getX() - radius; x <= center.getX() + radius; x++) {
            for (int z = center.getZ() - radius; z <= center.getZ() + radius; z++) {
                int y = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
                if (world.getBlockState(new BlockPos(x, y, z)).isOf(Blocks.DIRT_PATH)) {
                    path.put(BlockPos.asLong(x, 0, z), y);
                }
            }
        }
        // Columns with village buildings in them, to film a street with houses along it.
        buildings.clear();
        for (int x = center.getX() - radius; x <= center.getX() + radius; x++) {
            for (int z = center.getZ() - radius; z <= center.getZ() + radius; z++) {
                int top = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z);
                for (int y = top - 7; y < top; y++) {
                    var state = world.getBlockState(new BlockPos(x, y, z));
                    if (state.isOf(Blocks.OAK_PLANKS) || state.isOf(Blocks.COBBLESTONE) || state.isOf(Blocks.OAK_LOG)
                            || state.isOf(Blocks.STRIPPED_OAK_LOG) || state.isOf(Blocks.GLASS_PANE)
                            || state.isOf(Blocks.WHITE_TERRACOTTA) || state.isOf(Blocks.HAY_BLOCK)
                            || state.isOf(Blocks.OAK_STAIRS) || state.isOf(Blocks.BELL)) {
                        buildings.add(BlockPos.asLong(x, 0, z));
                        break;
                    }
                }
            }
        }
        BlockPos bestStart = null;
        Direction bestDir = Direction.SOUTH;
        int best = 0;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (Map.Entry<Long, Integer> e : path.entrySet()) {
            BlockPos p = BlockPos.fromLong(e.getKey());
            int pathY = e.getValue();
            for (Direction dir : Direction.Type.HORIZONTAL) {
                // Only count runs that start here (the cell behind is not part of it).
                Integer behind = path.get(BlockPos.asLong(p.getX() - dir.getOffsetX(), 0, p.getZ() - dir.getOffsetZ()));
                if (behind != null && behind.equals(pathY)) {
                    continue;
                }
                int n = 0;
                while (true) {
                    Integer y = path.get(BlockPos.asLong(p.getX() + dir.getOffsetX() * n, 0, p.getZ() + dir.getOffsetZ() * n));
                    if (y == null || !y.equals(pathY)) {
                        break;
                    }
                    n++;
                }
                if (n < 12) {
                    continue;
                }
                Direction side = dir.rotateYClockwise();
                int houses = 0;
                int walls = 0;
                for (int along = 0; along < n + 25; along++) {
                    for (int across = -10; across <= 10; across++) {
                        int x = p.getX() + dir.getOffsetX() * along + side.getOffsetX() * across;
                        int z = p.getZ() + dir.getOffsetZ() * along + side.getOffsetZ() * across;
                        if (Math.abs(across) >= 2 && along < n + 8 && buildings.contains(BlockPos.asLong(x, 0, z))) {
                            houses++;
                        }
                        // Hills or cliffs in front of the camera.
                        if (Math.abs(across) <= 4 && along >= 4
                                && world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z) > pathY + 4) {
                            if (!buildings.contains(BlockPos.asLong(x, 0, z))) {
                                walls++;
                            }
                        }
                    }
                }
                double score = Math.min(n, 24) + 0.12 * houses - 0.6 * walls;
                if (score > bestScore) {
                    bestScore = score;
                    best = n;
                    bestStart = new BlockPos(p.getX(), pathY, p.getZ());
                    bestDir = dir;
                }
            }
        }
        if (bestStart == null) {
            bestStart = world.getTopPosition(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, center).down();
        }
        streetLength = best;
        streetDir = bestDir;
        streetBlock = bestStart;
        streetStart = Vec3d.ofBottomCenter(bestStart.up());
        float yaw = bestDir.asRotation();
        System.out.println("FILM street " + best + " blocks from " + bestStart + " going " + bestDir);
        player.teleport(world, streetStart.x, streetStart.y, streetStart.z, yaw, 8F);
        player.setHeadYaw(yaw);
    }

    /**
     * A house ahead of the street start: the building column between {@code near} and {@code far} blocks
     * down the street (up to 12 to either side) with the most building around it.
     */
    public static BlockPos findHouse(MinecraftServer server, int near, int far) {
        ServerWorld world = server.getOverworld();
        Direction dir = streetDir;
        Direction side = dir.rotateYClockwise();
        BlockPos best = streetBlock.offset(dir, (near + far) / 2);
        int bestCount = -1;
        for (int along = near; along <= far; along++) {
            for (int across = -12; across <= 12; across++) {
                BlockPos p = streetBlock.offset(dir, along).offset(side, across);
                if (!buildings.contains(BlockPos.asLong(p.getX(), 0, p.getZ()))) {
                    continue;
                }
                int count = 0;
                for (int dx = -4; dx <= 4; dx++) {
                    for (int dz = -4; dz <= 4; dz++) {
                        if (buildings.contains(BlockPos.asLong(p.getX() + dx, 0, p.getZ() + dz))) {
                            count++;
                        }
                    }
                }
                if (count > bestCount) {
                    bestCount = count;
                    best = p;
                }
            }
        }
        int y = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, best.getX(), best.getZ());
        System.out.println("FILM house at " + best + " (" + bestCount + " building columns)");
        return new BlockPos(best.getX(), y, best.getZ());
    }

    /** Moves the player here, flying, looking at a point. */
    public static void view(ServerPlayerEntity player, Vec3d at, Vec3d target) {
        player.getAbilities().flying = true;
        player.sendAbilitiesUpdate();
        Vec3d eye = at.add(0, player.getStandingEyeHeight(), 0);
        Vec3d to = target.subtract(eye);
        float yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z));
        float pitch = (float) -Math.toDegrees(Math.atan2(to.y, Math.hypot(to.x, to.z)));
        player.networkHandler.requestTeleport(at.x, at.y, at.z, yaw, net.minecraft.util.math.MathHelper.clamp(pitch, -90, 90));
    }
}
