package io.github.efkrdnz.blockphone.client.spotify;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/** Forgiving reads from Spotify's JSON: a missing or null field gives the default. */
final class SpotifyJson {
    private SpotifyJson() {
    }

    static @Nullable JsonObject object(@Nullable JsonObject o, String key) {
        if (o == null) {
            return null;
        }
        JsonElement e = o.get(key);
        return e != null && e.isJsonObject() ? e.getAsJsonObject() : null;
    }

    static JsonArray array(@Nullable JsonObject o, String key) {
        if (o == null) {
            return new JsonArray();
        }
        JsonElement e = o.get(key);
        return e != null && e.isJsonArray() ? e.getAsJsonArray() : new JsonArray();
    }

    static String string(@Nullable JsonObject o, String key) {
        if (o == null) {
            return "";
        }
        JsonElement e = o.get(key);
        return e != null && e.isJsonPrimitive() ? e.getAsString() : "";
    }

    static int integer(@Nullable JsonObject o, String key, int fallback) {
        if (o == null) {
            return fallback;
        }
        JsonElement e = o.get(key);
        try {
            return e != null && e.isJsonPrimitive() ? e.getAsInt() : fallback;
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    static boolean bool(@Nullable JsonObject o, String key) {
        if (o == null) {
            return false;
        }
        JsonElement e = o.get(key);
        return e != null && e.isJsonPrimitive() && e.getAsBoolean();
    }

    static List<JsonObject> objects(JsonArray array) {
        List<JsonObject> list = new ArrayList<>();
        for (JsonElement e : array) {
            if (e != null && e.isJsonObject()) {
                list.add(e.getAsJsonObject());
            }
        }
        return list;
    }

    /** Names joined with commas, from an array of objects with a "name" (artists, say). */
    static String names(JsonArray array) {
        List<String> names = new ArrayList<>();
        for (JsonObject o : objects(array)) {
            String name = string(o, "name");
            if (!name.isEmpty()) {
                names.add(name);
            }
        }
        return String.join(", ", names);
    }

    /**
     * The image URL nearest {@code size} pixels without being smaller, from Spotify's list of
     * images (largest first); empty if there are none.
     */
    static String image(JsonArray images, int size) {
        String best = "";
        int bestSize = Integer.MAX_VALUE;
        String largest = "";
        int largestSize = -1;
        for (JsonObject image : objects(images)) {
            String url = string(image, "url");
            int w = integer(image, "width", 0);
            if (url.isEmpty()) {
                continue;
            }
            if (w == 0) {
                w = 300; // Unknown size: playlists made by players often have none.
            }
            if (w >= size && w < bestSize) {
                best = url;
                bestSize = w;
            }
            if (w > largestSize) {
                largest = url;
                largestSize = w;
            }
        }
        return best.isEmpty() ? largest : best;
    }
}
