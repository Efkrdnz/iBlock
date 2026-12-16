package io.github.efkrdnz.maidlink.client;

import com.google.gson.JsonObject;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import org.jetbrains.annotations.Nullable;

/** One of the player's maids, as the server last listed her. */
public record MaidEntry(String id, String name, String model, boolean live, int entity, long seenAt, String dim,
                        int x, int y, int z, String task, boolean sitting, boolean home, double health,
                        double maxHealth, int distance) {
    public static MaidEntry of(JsonObject json) {
        return new MaidEntry(
                json.get("id").getAsString(),
                json.get("name").getAsString(),
                str(json, "model"),
                json.has("live") && json.get("live").getAsBoolean(),
                json.has("entity") ? json.get("entity").getAsInt() : -1,
                json.has("seenAt") ? json.get("seenAt").getAsLong() : 0,
                str(json, "dim"),
                json.has("x") ? json.get("x").getAsInt() : 0,
                json.has("y") ? json.get("y").getAsInt() : 0,
                json.has("z") ? json.get("z").getAsInt() : 0,
                str(json, "task"),
                json.has("sitting") && json.get("sitting").getAsBoolean(),
                json.has("home") && json.get("home").getAsBoolean(),
                json.has("health") ? json.get("health").getAsDouble() : 0,
                json.has("maxHealth") ? json.get("maxHealth").getAsDouble() : 20,
                json.has("distance") ? json.get("distance").getAsInt() : -1);
    }

    /** A maid the server didn't list just now: only her chat is known. */
    public static MaidEntry away(String id, String name) {
        return new MaidEntry(id, name, "", false, -1, 0, "", 0, 0, 0, "", false, false, 0, 20, -1);
    }

    private static String str(JsonObject json, String key) {
        return json.has(key) && !json.get(key).isJsonNull() ? json.get(key).getAsString() : "";
    }

    /** Her entity on this client, if she's close enough to be drawn. */
    @Nullable
    public Entity onClient() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null || entity < 0) {
            return null;
        }
        Entity e = client.world.getEntityById(entity);
        return e != null && !e.isRemoved() && e.getUuidAsString().equals(id) ? e : null;
    }
}
