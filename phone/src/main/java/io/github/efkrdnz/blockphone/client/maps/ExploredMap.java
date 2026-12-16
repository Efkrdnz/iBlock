package io.github.efkrdnz.blockphone.client.maps;

import io.github.efkrdnz.blockphone.BlockPhone;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.util.math.ChunkPos;

/**
 * Everything the player has seen, as one vanilla map colour byte per block column, kept on
 * this computer in {@code .minecraft/blockphone/explored/<world or server>/<dimension>/}.
 * The world is split into regions of 512×512 blocks; each is a compressed file of 256 KiB
 * raw. Regions are loaded when the map needs them and written back in the background.
 */
final class ExploredMap {
    private static final int SHIFT = 9;
    private static final int SIZE = 1 << SHIFT;
    private static final int MAX_REGIONS = 64;
    private static final int VERSION = 1;

    private static final ExecutorService WRITER = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "BlockPhone map writer");
        thread.setDaemon(true);
        return thread;
    });

    /** A region; {@code data} is null while nothing in it has been seen. */
    private static final class Region {
        byte[] data;
        boolean dirty;
    }

    private static final Map<Long, Region> REGIONS = new LinkedHashMap<>(64, 0.75F, true);
    /** Folder of the world and dimension the loaded regions belong to. */
    private static Path folder;

    private ExploredMap() {
    }

    /** Switches to the folder for this world and dimension, saving what was loaded before. */
    static void use(String worldKey, String dimension) {
        Path next = FabricLoader.getInstance().getGameDir().resolve("blockphone").resolve("explored")
                .resolve(worldKey).resolve(dimension.replaceAll("[^A-Za-z0-9._-]", "_"));
        if (!next.equals(folder)) {
            unload();
            folder = next;
        }
    }

    static boolean ready() {
        return folder != null;
    }

    /** The colour byte at (x, z); 0 if never seen. */
    static byte get(int x, int z) {
        Region region = region(x >> SHIFT, z >> SHIFT);
        return region.data == null ? 0 : region.data[index(x, z)];
    }

    /** Stores a 16×16 chunk of colour bytes, indexed (z &lt;&lt; 4) | x. */
    static void putChunk(int chunkX, int chunkZ, byte[] colors) {
        int baseX = chunkX << 4;
        int baseZ = chunkZ << 4;
        Region region = region(baseX >> SHIFT, baseZ >> SHIFT);
        if (region.data == null) {
            region.data = new byte[SIZE * SIZE];
        }
        for (int lz = 0; lz < 16; lz++) {
            int row = index(baseX, baseZ + lz);
            for (int lx = 0; lx < 16; lx++) {
                byte b = colors[(lz << 4) | lx];
                if (b != 0 && region.data[row + lx] != b) {
                    region.data[row + lx] = b;
                    region.dirty = true;
                }
            }
        }
    }

    private static int index(int x, int z) {
        return ((z & (SIZE - 1)) << SHIFT) | (x & (SIZE - 1));
    }

    private static Region region(int rx, int rz) {
        long key = ChunkPos.toLong(rx, rz);
        Region region = REGIONS.get(key);
        if (region == null) {
            region = new Region();
            region.data = read(file(rx, rz));
            REGIONS.put(key, region);
            if (REGIONS.size() > MAX_REGIONS) {
                Iterator<Map.Entry<Long, Region>> it = REGIONS.entrySet().iterator();
                Map.Entry<Long, Region> eldest = it.next();
                save(eldest.getKey(), eldest.getValue());
                it.remove();
            }
        }
        return region;
    }

    private static Path file(int rx, int rz) {
        return folder.resolve("r." + rx + "." + rz + ".bin");
    }

    private static byte[] read(Path file) {
        if (!Files.exists(file)) {
            return null;
        }
        try (InputStream raw = Files.newInputStream(file);
                DataInputStream in = new DataInputStream(new InflaterInputStream(raw))) {
            if (in.readInt() != VERSION) {
                return null;
            }
            byte[] data = new byte[SIZE * SIZE];
            in.readFully(data);
            return data;
        } catch (IOException e) {
            BlockPhone.LOGGER.warn("Could not read explored map {}", file, e);
            return null;
        }
    }

    private static void save(long key, Region region) {
        if (!region.dirty || region.data == null || folder == null) {
            return;
        }
        region.dirty = false;
        byte[] copy = region.data.clone();
        Path file = file(ChunkPos.getPackedX(key), ChunkPos.getPackedZ(key));
        WRITER.execute(() -> {
            try {
                Files.createDirectories(file.getParent());
                Path temp = file.resolveSibling(file.getFileName() + ".tmp");
                try (OutputStream out = new DeflaterOutputStream(Files.newOutputStream(temp))) {
                    out.write(new byte[] {0, 0, 0, VERSION});
                    out.write(copy);
                }
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException e) {
                BlockPhone.LOGGER.warn("Could not save explored map {}", file, e);
            }
        });
    }

    /** Writes changed regions in the background. */
    static void flush() {
        REGIONS.forEach(ExploredMap::save);
    }

    /** Saves and forgets everything loaded, e.g. when leaving a world. */
    static void unload() {
        flush();
        REGIONS.clear();
        folder = null;
    }

    /** Waits briefly for pending writes; called when the game closes. */
    static void awaitWrites() {
        WRITER.shutdown();
        try {
            WRITER.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
