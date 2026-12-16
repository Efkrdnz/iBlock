package io.github.efkrdnz.blockphone.client.maps;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import io.github.efkrdnz.blockphone.BlockPhone;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.util.WorldSavePath;

/**
 * The coordinate saver: named places, saved on this computer, one file per world or
 * server in {@code .minecraft/blockphone/places/}.
 */
public final class Places {
    /** Marker colours to choose from (ARGB). */
    public static final int[] COLORS = {0xFFE04848, 0xFFF0A030, 0xFFF0E040, 0xFF50D060, 0xFF40C8E0, 0xFF4878F0, 0xFFB060E0, 0xFFF0F0F0};
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /** A saved spot. {@code dimension} is the dimension id, such as minecraft:overworld. */
    public record Place(String name, int x, int y, int z, String dimension, int color) {
    }

    private static List<Place> places = new ArrayList<>();
    private static String loadedKey;

    private Places() {
    }

    public static List<Place> all() {
        ensureLoaded();
        return places;
    }

    /** Places in the dimension the player is in. */
    public static List<Place> here() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null) {
            return List.of();
        }
        String dimension = client.world.getRegistryKey().getValue().toString();
        return all().stream().filter(p -> p.dimension().equals(dimension)).toList();
    }

    public static void add(Place place) {
        ensureLoaded();
        places.add(place);
        save();
    }

    public static void remove(Place place) {
        ensureLoaded();
        places.remove(place);
        save();
    }

    /** Forgets the loaded list, so the next world loads its own. */
    public static void unload() {
        loadedKey = null;
        places = new ArrayList<>();
    }

    private static void ensureLoaded() {
        String key = worldKey();
        if (key.equals(loadedKey)) {
            return;
        }
        loadedKey = key;
        places = new ArrayList<>();
        Path file = file(key);
        if (Files.exists(file)) {
            try (Reader reader = Files.newBufferedReader(file)) {
                List<Place> read = GSON.fromJson(reader, new TypeToken<List<Place>>() { }.getType());
                if (read != null) {
                    places.addAll(read);
                }
            } catch (IOException | RuntimeException e) {
                BlockPhone.LOGGER.warn("Could not read saved places {}", file, e);
            }
        }
    }

    private static void save() {
        Path file = file(loadedKey);
        try {
            Files.createDirectories(file.getParent());
            try (Writer writer = Files.newBufferedWriter(file)) {
                GSON.toJson(places, writer);
            }
        } catch (IOException e) {
            BlockPhone.LOGGER.warn("Could not save places {}", file, e);
        }
    }

    private static Path file(String key) {
        return FabricLoader.getInstance().getGameDir().resolve("blockphone").resolve("places").resolve(key + ".json");
    }

    /** "sp_<world folder>" in single player, "mp_<server address>" on a server. */
    static String worldKey() {
        MinecraftClient client = MinecraftClient.getInstance();
        String key;
        if (client.getServer() != null) {
            Path root = client.getServer().getSavePath(WorldSavePath.ROOT).toAbsolutePath().normalize();
            key = "sp_" + root.getFileName();
        } else {
            ServerInfo server = client.getCurrentServerEntry();
            key = "mp_" + (server != null ? server.address : "unknown");
        }
        return key.replaceAll("[^A-Za-z0-9._-]", "_");
    }

    /** Compass direction from (fromX, fromZ) to (toX, toZ): N, NE, E... */
    public static String compass(double fromX, double fromZ, double toX, double toZ) {
        double angle = Math.toDegrees(Math.atan2(toX - fromX, -(toZ - fromZ)));
        String[] names = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        return names[(int) Math.floorMod(Math.round(angle / 45.0), 8)];
    }
}
