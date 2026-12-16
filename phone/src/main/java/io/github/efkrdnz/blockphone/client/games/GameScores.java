package io.github.efkrdnz.blockphone.client.games;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import io.github.efkrdnz.blockphone.BlockPhone;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.MinecraftClient;

/** Best scores of the phone's games, in {@code .minecraft/blockphone/games.json}. */
final class GameScores {
    private static final Gson GSON = new Gson();
    private static Map<String, Integer> best;

    private GameScores() {
    }

    private static Path file() {
        return MinecraftClient.getInstance().runDirectory.toPath().resolve("blockphone").resolve("games.json");
    }

    private static Map<String, Integer> scores() {
        if (best == null) {
            best = new HashMap<>();
            Path file = file();
            if (Files.isRegularFile(file)) {
                try (Reader reader = Files.newBufferedReader(file)) {
                    JsonObject json = GSON.fromJson(reader, JsonObject.class);
                    if (json != null) {
                        json.entrySet().forEach(e -> best.put(e.getKey(), e.getValue().getAsInt()));
                    }
                } catch (Exception e) {
                    BlockPhone.LOGGER.warn("Could not read {}", file, e);
                }
            }
        }
        return best;
    }

    static int best(String game) {
        return scores().getOrDefault(game, 0);
    }

    /** Records a score; returns true if it is a new best. */
    static boolean submit(String game, int score) {
        if (score <= best(game)) {
            return false;
        }
        scores().put(game, score);
        Path file = file();
        try {
            Files.createDirectories(file.getParent());
            JsonObject json = new JsonObject();
            scores().forEach(json::addProperty);
            try (Writer writer = Files.newBufferedWriter(file)) {
                GSON.toJson(json, writer);
            }
        } catch (Exception e) {
            BlockPhone.LOGGER.warn("Could not write {}", file, e);
        }
        return true;
    }
}
