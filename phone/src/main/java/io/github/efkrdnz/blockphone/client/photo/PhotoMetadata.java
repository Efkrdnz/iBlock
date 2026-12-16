package io.github.efkrdnz.blockphone.client.photo;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.efkrdnz.blockphone.BlockPhone;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.SharedConstants;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

/**
 * Everything recorded about a photo when it is taken, stored as JSON next to the PNG.
 *
 * <p>Each {@link Field} says whether it is private by default. When a photo is posted
 * (BlockSocial), the poster picks which fields go with the post; private ones start
 * unticked. The photo file itself never leaves the computer with this data unless the
 * player shares it.
 */
public final class PhotoMetadata {
    /** Fields shown in the photo's details, in display order. */
    public enum Field {
        TAKEN("taken", false, "taken"),
        PHOTOGRAPHER("photographer", false, "photographer"),
        /** The site a picture or video was saved from in the Browser. */
        SOURCE("source", false, "source"),
        WORLD("world", false, "world", "singleplayer"),
        DIMENSION("dimension", false, "dimension"),
        BIOME("biome", false, "biome"),
        COORDINATES("coordinates", true, "x", "y", "z"),
        FACING("facing", false, "yaw", "pitch"),
        TIME("time", false, "day", "timeOfDay"),
        WEATHER("weather", false, "weather"),
        PLAYERS("players", false, "players"),
        GAME_MODE("game_mode", false, "gameMode"),
        SEED("seed", true, "seed"),
        GAME_VERSION("game_version", false, "gameVersion"),
        MOD_VERSION("mod_version", false, "modVersion"),
        CAMERA("camera", false, "filter", "selfie", "zoom");

        private final String key;
        private final boolean privateByDefault;
        private final List<String> jsonKeys;

        Field(String key, boolean privateByDefault, String... jsonKeys) {
            this.key = key;
            this.privateByDefault = privateByDefault;
            this.jsonKeys = List.of(jsonKeys);
        }

        /** The JSON properties that hold this field. */
        public List<String> jsonKeys() {
            return jsonKeys;
        }

        public String key() {
            return key;
        }

        /** Coordinates and seed can lead others to a base, so they are not shared unless chosen. */
        public boolean privateByDefault() {
            return privateByDefault;
        }

        public Text label() {
            return Text.translatable("photo.blockphone.field." + key);
        }
    }

    /** One line of the details view. */
    public record Entry(Field field, Text value) {
    }

    /** How far away other players can be to be listed as "in the photo". */
    private static final double NEARBY_PLAYER_RANGE = 48.0;

    private PhotoMetadata() {
    }

    /** Collects metadata for a photo being taken right now. */
    public static JsonObject capture(MinecraftClient client, PhotoFilter filter, boolean selfie, float zoom) {
        JsonObject json = new JsonObject();
        json.addProperty("taken", OffsetDateTime.now().toString());
        json.addProperty("gameVersion", SharedConstants.getGameVersion().getName());
        json.addProperty("modVersion", FabricLoader.getInstance().getModContainer(BlockPhone.MOD_ID)
                .map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse("?"));
        json.addProperty("filter", filter.key());
        json.addProperty("selfie", selfie);
        json.addProperty("zoom", Math.round(zoom * 10) / 10.0);

        ClientPlayerEntity player = client.player;
        ClientWorld world = client.world;
        if (player == null || world == null) {
            return json;
        }
        BlockPos pos = player.getBlockPos();
        json.addProperty("photographer", player.getGameProfile().getName());
        json.addProperty("x", pos.getX());
        json.addProperty("y", pos.getY());
        json.addProperty("z", pos.getZ());
        json.addProperty("yaw", Math.round(MathHelper.wrapDegrees(player.getYaw()) * 10) / 10.0);
        json.addProperty("pitch", Math.round(player.getPitch() * 10) / 10.0);
        json.addProperty("dimension", world.getRegistryKey().getValue().toString());
        world.getBiome(pos).getKey().ifPresent(key -> json.addProperty("biome", key.getValue().toString()));
        json.addProperty("day", world.getTimeOfDay() / 24000L + 1);
        json.addProperty("timeOfDay", Math.floorMod(world.getTimeOfDay(), 24000L));
        json.addProperty("weather", world.isThundering() ? "thunder" : world.isRaining() ? "rain" : "clear");
        if (client.interactionManager != null) {
            json.addProperty("gameMode", client.interactionManager.getCurrentGameMode().getName());
        }

        if (client.getServer() != null) {
            // Single player (or hosting LAN): the world and its seed are known.
            json.addProperty("singleplayer", true);
            json.addProperty("world", client.getServer().getSaveProperties().getLevelName());
            json.addProperty("seed", String.valueOf(client.getServer().getOverworld().getSeed()));
        } else {
            // On a server the seed is not sent to clients, so it is left out.
            json.addProperty("singleplayer", false);
            ServerInfo server = client.getCurrentServerEntry();
            json.addProperty("world", server != null ? server.name : "");
        }

        JsonArray players = new JsonArray();
        Vec3d eye = player.getEyePos();
        world.getPlayers().stream()
                .filter(other -> other != player && !other.isInvisibleTo(player))
                .filter(other -> other.squaredDistanceTo(eye) < NEARBY_PLAYER_RANGE * NEARBY_PLAYER_RANGE)
                .filter(other -> selfie || player.canSee(other))
                .sorted(Comparator.comparingDouble(other -> other.squaredDistanceTo(eye)))
                .map(AbstractClientPlayerEntity::getGameProfile)
                .forEach(profile -> players.add(profile.getName()));
        json.add("players", players);
        return json;
    }

    /** A copy of {@code json} with only the chosen fields, e.g. the ones a poster shares. */
    public static JsonObject select(JsonObject json, Collection<Field> fields) {
        JsonObject out = new JsonObject();
        for (Field field : fields) {
            for (String key : field.jsonKeys()) {
                if (json.has(key)) {
                    out.add(key, json.get(key).deepCopy());
                }
            }
        }
        return out;
    }

    /** The fields of a photo's metadata that are present, formatted for display. */
    public static List<Entry> describe(JsonObject json) {
        List<Entry> entries = new ArrayList<>();
        for (Field field : Field.values()) {
            Text value = format(field, json);
            if (value != null) {
                entries.add(new Entry(field, value));
            }
        }
        return entries;
    }

    private static Text format(Field field, JsonObject json) {
        switch (field) {
            case TAKEN -> {
                String taken = string(json, "taken");
                if (taken == null) {
                    return null;
                }
                try {
                    return Text.literal(PhotoDates.format(OffsetDateTime.parse(taken)));
                } catch (Exception e) {
                    return Text.literal(taken);
                }
            }
            case PHOTOGRAPHER -> {
                return literal(string(json, "photographer"));
            }
            case SOURCE -> {
                String source = string(json, "source");
                if (source == null || source.isEmpty()) {
                    return null;
                }
                try {
                    String host = java.net.URI.create(source).getHost();
                    return Text.literal(host == null ? source : host.startsWith("www.") ? host.substring(4) : host);
                } catch (IllegalArgumentException e) {
                    return Text.literal(source);
                }
            }
            case WORLD -> {
                String world = string(json, "world");
                if (world == null || world.isEmpty()) {
                    return null;
                }
                boolean singleplayer = json.has("singleplayer") && json.get("singleplayer").getAsBoolean();
                return Text.translatable(singleplayer ? "photo.blockphone.world.singleplayer" : "photo.blockphone.world.server", world);
            }
            case DIMENSION -> {
                return idName(string(json, "dimension"));
            }
            case BIOME -> {
                String biome = string(json, "biome");
                if (biome == null) {
                    return null;
                }
                String[] parts = biome.split(":", 2);
                return parts.length == 2 ? Text.translatable("biome." + parts[0] + "." + parts[1]) : Text.literal(biome);
            }
            case COORDINATES -> {
                if (!json.has("x") || !json.has("y") || !json.has("z")) {
                    return null;
                }
                return Text.literal(json.get("x").getAsInt() + ", " + json.get("y").getAsInt() + ", " + json.get("z").getAsInt());
            }
            case FACING -> {
                if (!json.has("yaw")) {
                    return null;
                }
                float yaw = json.get("yaw").getAsFloat();
                Direction direction = Direction.fromRotation(yaw);
                return Text.translatable("photo.blockphone.facing", Text.translatable("photo.blockphone.direction." + direction.asString()),
                        Math.round(MathHelper.wrapDegrees(yaw)));
            }
            case TIME -> {
                if (!json.has("timeOfDay")) {
                    return null;
                }
                long ticks = json.get("timeOfDay").getAsLong();
                String clock = String.format(Locale.ROOT, "%02d:%02d", (ticks / 1000 + 6) % 24, (ticks % 1000) * 60 / 1000);
                return json.has("day")
                        ? Text.translatable("photo.blockphone.time", json.get("day").getAsLong(), clock)
                        : Text.literal(clock);
            }
            case WEATHER -> {
                String weather = string(json, "weather");
                return weather == null ? null : Text.translatable("photo.blockphone.weather." + weather);
            }
            case PLAYERS -> {
                if (!json.has("players") || !json.get("players").isJsonArray() || json.getAsJsonArray("players").isEmpty()) {
                    return null;
                }
                List<String> names = new ArrayList<>();
                for (JsonElement name : json.getAsJsonArray("players")) {
                    names.add(name.getAsString());
                }
                return Text.literal(String.join(", ", names));
            }
            case GAME_MODE -> {
                String mode = string(json, "gameMode");
                return mode == null ? null : GameMode.byName(mode, GameMode.SURVIVAL).getTranslatableName();
            }
            case SEED -> {
                return literal(string(json, "seed"));
            }
            case GAME_VERSION -> {
                String version = string(json, "gameVersion");
                return version == null ? null : Text.literal("Minecraft " + version);
            }
            case MOD_VERSION -> {
                String version = string(json, "modVersion");
                return version == null ? null : Text.literal("BlockPhone " + version);
            }
            case CAMERA -> {
                boolean selfie = json.has("selfie") && json.get("selfie").getAsBoolean();
                Text kind = Text.translatable(selfie ? "gallery.blockphone.kind.selfie" : "gallery.blockphone.kind.photo");
                PhotoFilter filter = PhotoFilter.byKey(string(json, "filter") == null ? "none" : string(json, "filter"));
                double zoom = json.has("zoom") ? json.get("zoom").getAsDouble() : 1.0;
                MutableText camera = Text.empty().append(kind);
                if (filter != PhotoFilter.NONE) {
                    camera.append(" · ").append(Text.translatable("photo.blockphone.camera.filter", filter.displayName()));
                }
                return camera.append(" · ").append(Text.translatable("photo.blockphone.camera.zoom", String.format(Locale.ROOT, "%.1fx", zoom)));
            }
            default -> {
                return null;
            }
        }
    }

    private static String string(JsonObject json, String key) {
        return json.has(key) && json.get(key).isJsonPrimitive() ? json.get(key).getAsString() : null;
    }

    private static Text literal(String value) {
        return value == null || value.isEmpty() ? null : Text.literal(value);
    }

    /** "minecraft:the_nether" → "The Nether". */
    private static Text idName(String id) {
        if (id == null) {
            return null;
        }
        String path = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
        StringBuilder name = new StringBuilder();
        for (String word : path.split("_")) {
            if (!word.isEmpty()) {
                name.append(name.isEmpty() ? "" : " ").append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
            }
        }
        return Text.literal(name.toString());
    }
}
