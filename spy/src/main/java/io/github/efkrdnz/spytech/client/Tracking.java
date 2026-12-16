package io.github.efkrdnz.spytech.client;

import com.google.gson.JsonObject;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.MinecraftClient;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

/** Bugged phones being tracked: their last known place, asked for every two seconds. */
public final class Tracking {
    /** A tracked phone. {@code pos} is null until the first answer arrives. */
    public static final class Tracked {
        public final String name;
        @Nullable
        public Vec3d pos;
        @Nullable
        public RegistryKey<World> dimension;
        boolean asking;

        Tracked(String name) {
            this.name = name;
        }
    }

    private static final Map<UUID, Tracked> tracked = new LinkedHashMap<>();
    private static int ticks;

    private Tracking() {
    }

    public static Map<UUID, Tracked> tracked() {
        return tracked;
    }

    public static boolean tracking(UUID player) {
        return tracked.containsKey(player);
    }

    public static void start(UUID player, String name) {
        tracked.putIfAbsent(player, new Tracked(name));
        ticks = 39;
    }

    /** Stops tracking this phone, or every phone when null. */
    public static void stop(@Nullable UUID player) {
        if (player == null) {
            tracked.clear();
        } else {
            tracked.remove(player);
        }
    }

    static void tick(MinecraftClient client) {
        if (tracked.isEmpty() || client.world == null || ++ticks < 40) {
            return;
        }
        ticks = 0;
        tracked.forEach((id, t) -> {
            if (t.asking) {
                return;
            }
            t.asking = true;
            JsonObject args = new JsonObject();
            args.addProperty("id", id.toString());
            SpyClient.request("locate", args).whenComplete((json, error) -> client.execute(() -> {
                t.asking = false;
                if (error != null) {
                    String key = SpyException.key(error);
                    if (key.equals("not_bugged")) {
                        tracked.remove(id);
                    } else if (key.equals("offline")) {
                        t.pos = null;
                    }
                    return;
                }
                t.pos = new Vec3d(json.get("x").getAsDouble(), json.get("y").getAsDouble(), json.get("z").getAsDouble());
                t.dimension = RegistryKey.of(RegistryKeys.WORLD, Identifier.of(json.get("dim").getAsString()));
            }));
        });
    }
}
