package io.github.efkrdnz.blocktech.client;

import com.google.gson.JsonObject;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

/** One of the player's devices, as the server last described it. */
public record TechDevice(String id, String type, String name, RegistryKey<World> dimension, BlockPos pos,
                         boolean online, Direction facing, float yaw, float pitch, boolean alerts,
                         int paper, int ink, int entity) {
    public static TechDevice of(JsonObject json) {
        Direction facing = json.has("facing") ? Direction.byName(json.get("facing").getAsString()) : null;
        return new TechDevice(
                json.get("id").getAsString(),
                json.get("type").getAsString(),
                json.get("name").getAsString(),
                RegistryKey.of(RegistryKeys.WORLD, Identifier.of(json.get("dim").getAsString())),
                new BlockPos(json.get("x").getAsInt(), json.get("y").getAsInt(), json.get("z").getAsInt()),
                json.get("online").getAsBoolean(),
                facing == null ? Direction.NORTH : facing,
                json.has("yaw") ? json.get("yaw").getAsFloat() : 0,
                json.has("pitch") ? json.get("pitch").getAsFloat() : 0,
                !json.has("alerts") || json.get("alerts").getAsBoolean(),
                json.has("paper") ? json.get("paper").getAsInt() : 0,
                json.has("ink") ? json.get("ink").getAsInt() : 0,
                json.has("entity") ? json.get("entity").getAsInt() : -1);
    }

    public boolean camera() {
        return type.equals("camera");
    }

    /** A MinePro strapped to a pet. */
    public boolean petCam() {
        return type.equals("minepro");
    }

    public boolean printer() {
        return type.equals("printer");
    }

    /** "x, y, z" and the dimension if it isn't the Overworld. */
    public String where() {
        String coords = pos.getX() + ", " + pos.getY() + ", " + pos.getZ();
        return dimension == World.OVERWORLD ? coords : coords + " (" + dimension.getValue().getPath().replace('_', ' ') + ")";
    }
}
