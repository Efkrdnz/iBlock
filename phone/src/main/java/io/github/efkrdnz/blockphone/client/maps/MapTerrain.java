package io.github.efkrdnz.blockphone.client.maps;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.block.BlockState;
import net.minecraft.block.MapColor;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.Util;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.Heightmap;

/**
 * Map colours of the terrain in vanilla map colours with height shading. Every chunk the
 * client loads is read in the background (a few per tick) and remembered in
 * {@link ExploredMap}, so the map shows everywhere you have been, across sessions. Chunks
 * near you are re-read now and then to pick up changes, and loaded chunks on the open map
 * every few seconds.
 */
public final class MapTerrain {
    /** Shown for terrain never seen. */
    public static final int UNKNOWN = 0xFF101014;
    private static final long REFRESH_MS = 3000;
    /** Chunks re-read per map frame at most, so zooming out does not stall the game. */
    private static final int CHUNKS_PER_FRAME = 48;
    /** Newly loaded chunks recorded per tick. */
    private static final int CHUNKS_PER_TICK = 16;
    /** Every this many ticks, chunks within {@link #NEAR} chunks of the player are re-read. */
    private static final int NEAR_INTERVAL = 100;
    private static final int NEAR = 3;
    private static final int SAVE_INTERVAL = 20 * 30;

    /** NativeImage (ABGR) colour for each map colour byte. */
    private static final int[] PALETTE = new int[256];

    static {
        for (int i = 0; i < 256; i++) {
            PALETTE[i] = i < 4 ? UNKNOWN : MapColor.getRenderColor(i) | 0xFF000000;
        }
    }

    private static final ArrayDeque<Long> PENDING = new ArrayDeque<>();
    private static final Set<Long> PENDING_SET = new HashSet<>();
    /** When each chunk was last read this session. */
    private static final Map<Long, Long> READ_AT = new HashMap<>();
    private static ClientWorld world;
    private static int budget;
    private static int ticks;

    private MapTerrain() {
    }

    /** A chunk arrived from the server: read it soon. */
    public static void chunkLoaded(ClientWorld chunkWorld, ChunkPos pos) {
        if (chunkWorld == world) {
            queue(pos.toLong());
        }
    }

    private static void queue(long key) {
        if (PENDING_SET.add(key)) {
            PENDING.add(key);
        }
    }

    /** Called every client tick: records waiting chunks and saves now and then. */
    public static void tick(MinecraftClient client) {
        if (client.world == null || client.player == null) {
            return;
        }
        ensureWorld(client.world);
        ticks++;
        if (ticks % NEAR_INTERVAL == 0) {
            ChunkPos center = client.player.getChunkPos();
            for (int dx = -NEAR; dx <= NEAR; dx++) {
                for (int dz = -NEAR; dz <= NEAR; dz++) {
                    queue(ChunkPos.toLong(center.x + dx, center.z + dz));
                }
            }
        }
        for (int i = 0; i < CHUNKS_PER_TICK && !PENDING.isEmpty(); i++) {
            long key = PENDING.poll();
            PENDING_SET.remove(key);
            int cx = ChunkPos.getPackedX(key);
            int cz = ChunkPos.getPackedZ(key);
            if (world.getChunkManager().isChunkLoaded(cx, cz)) {
                record(cx, cz);
            }
        }
        if (ticks % SAVE_INTERVAL == 0) {
            ExploredMap.flush();
        }
    }

    /** Switches storage when the world or dimension changes. */
    private static void ensureWorld(ClientWorld current) {
        if (current != world) {
            world = current;
            PENDING.clear();
            PENDING_SET.clear();
            READ_AT.clear();
            ExploredMap.use(Places.worldKey(), current.getRegistryKey().getValue().toString());
        }
    }

    /** Call once before reading a frame's worth of colours. */
    public static void beginFrame() {
        budget = CHUNKS_PER_FRAME;
    }

    /** Colour of the column at (x, z), as NativeImage ABGR; {@link #UNKNOWN} if never seen. */
    public static int color(ClientWorld current, int x, int z) {
        ensureWorld(current);
        int cx = x >> 4;
        int cz = z >> 4;
        if (budget > 0) {
            long key = ChunkPos.toLong(cx, cz);
            Long readAt = READ_AT.get(key);
            if ((readAt == null || Util.getMeasuringTimeMs() - readAt > REFRESH_MS)
                    && world.getChunkManager().isChunkLoaded(cx, cz)) {
                budget--;
                record(cx, cz);
            }
        }
        return PALETTE[ExploredMap.get(x, z) & 0xFF];
    }

    /** Saves and forgets everything, when leaving a world. */
    public static void clear() {
        ExploredMap.unload();
        PENDING.clear();
        PENDING_SET.clear();
        READ_AT.clear();
        world = null;
    }

    /** Called when the game closes. */
    public static void shutdown() {
        clear();
        ExploredMap.awaitWrites();
    }

    private static void record(int cx, int cz) {
        READ_AT.put(ChunkPos.toLong(cx, cz), Util.getMeasuringTimeMs());
        ExploredMap.putChunk(cx, cz, read(cx, cz));
    }

    private static byte[] read(int cx, int cz) {
        byte[] colors = new byte[256];
        boolean ceiling = world.getDimension().hasCeiling();
        var player = MinecraftClient.getInstance().player;
        int startY = player != null ? player.getBlockY() + 2 : 64;
        // Without the chunk to the north, its heights are unknown: shade the edge flat.
        boolean northLoaded = world.getChunkManager().isChunkLoaded(cx, cz - 1);
        BlockPos.Mutable pos = new BlockPos.Mutable();
        int baseX = cx << 4;
        int baseZ = cz << 4;
        for (int lx = 0; lx < 16; lx++) {
            int x = baseX + lx;
            int north = northLoaded ? surfaceY(pos, x, baseZ - 1, ceiling, startY) : Integer.MIN_VALUE;
            for (int lz = 0; lz < 16; lz++) {
                int z = baseZ + lz;
                int y = surfaceY(pos, x, z, ceiling, startY);
                if (north == Integer.MIN_VALUE) {
                    north = y;
                }
                BlockState state = world.getBlockState(pos.set(x, y, z));
                MapColor color = state.getMapColor(world, pos);
                MapColor.Brightness brightness = y > north ? MapColor.Brightness.HIGH
                        : y < north ? MapColor.Brightness.LOW : MapColor.Brightness.NORMAL;
                colors[(lz << 4) | lx] = color == MapColor.CLEAR ? 0 : color.getRenderColorByte(brightness);
                north = y;
            }
        }
        return colors;
    }

    /** Y of the top block in a column; below the ceiling in the Nether. */
    private static int surfaceY(BlockPos.Mutable pos, int x, int z, boolean ceiling, int startY) {
        if (!ceiling) {
            return world.getTopY(Heightmap.Type.WORLD_SURFACE, x, z) - 1;
        }
        for (int y = startY; y > startY - 48 && y > world.getBottomY(); y--) {
            if (!world.getBlockState(pos.set(x, y, z)).isAir()) {
                return y;
            }
        }
        return startY;
    }
}
