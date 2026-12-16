package io.github.efkrdnz.spytech.client;

import com.google.gson.JsonObject;
import io.github.efkrdnz.blocktech.client.TechDevice;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import org.jetbrains.annotations.Nullable;

/** Something GhostNet found nearby, as the server described it. */
public record SpyTarget(String kind, String id, String name, String owner, boolean mine, boolean sight,
                        boolean bugged, int access, int jammed, int entity, BlockPos pos, JsonObject json) {
    public static SpyTarget of(JsonObject json) {
        return new SpyTarget(
                json.get("kind").getAsString(),
                json.get("id").getAsString(),
                // A door's name is its block's, in your language.
                json.get("kind").getAsString().equals("door")
                        ? net.minecraft.client.resource.language.I18n.translate(json.get("name").getAsString())
                        : json.get("name").getAsString(),
                json.has("owner") ? json.get("owner").getAsString() : "",
                json.has("mine") && json.get("mine").getAsBoolean(),
                !json.has("sight") || json.get("sight").getAsBoolean(),
                json.has("bugged") && json.get("bugged").getAsBoolean(),
                json.has("access") ? json.get("access").getAsInt() : 0,
                json.has("jammed") ? json.get("jammed").getAsInt() : 0,
                json.has("entity") ? json.get("entity").getAsInt() : -1,
                new BlockPos(json.get("x").getAsInt(), json.get("y").getAsInt(), json.get("z").getAsInt()),
                json);
    }

    public boolean player() {
        return kind.equals("player");
    }

    public boolean camera() {
        return kind.equals("camera");
    }

    public boolean printer() {
        return kind.equals("printer");
    }

    public boolean minePro() {
        return kind.equals("minepro");
    }

    /** A door, trapdoor or fence gate. */
    public boolean door() {
        return kind.equals("door");
    }

    public boolean open() {
        return json.has("open") && json.get("open").getAsBoolean();
    }

    /** Seconds left on a door's lock, or 0. */
    public int locked() {
        return json.has("locked") ? json.get("locked").getAsInt() : 0;
    }

    /** The target's entity on this client (players and pets), if it is loaded. */
    @Nullable
    public Entity loadedEntity() {
        MinecraftClient client = MinecraftClient.getInstance();
        return client.world == null || entity < 0 ? null : client.world.getEntityById(entity);
    }

    /** Where to draw the target's box: its middle, and how tall it is. */
    @Nullable
    public Vec3d[] bounds(float tickDelta) {
        if (player() || minePro()) {
            Entity e = loadedEntity();
            if (e == null) {
                return null;
            }
            Vec3d feet = e.getLerpedPos(tickDelta);
            return new Vec3d[]{feet, feet.add(0, e.getHeight(), 0)};
        }
        Vec3d base = Vec3d.of(pos);
        if (door()) {
            String shape = json.has("shape") ? json.get("shape").getAsString() : "door";
            return shape.equals("door")
                    ? new Vec3d[]{base.add(0.5, 0, 0.5), base.add(0.5, 2, 0.5)}
                    : shape.equals("trapdoor")
                    ? new Vec3d[]{base.add(0.5, 0.2, 0.5), base.add(0.5, 0.8, 0.5)}
                    : new Vec3d[]{base.add(0.5, 0, 0.5), base.add(0.5, 1.5, 0.5)};
        }
        return camera()
                ? new Vec3d[]{base.add(0.5, 0.15, 0.5), base.add(0.5, 0.85, 0.5)}
                : new Vec3d[]{base.add(0.5, 0, 0.5), base.add(0.5, 1, 0.5)};
    }

    /** As a BlockTech device, to open its feed. */
    public TechDevice device() {
        return TechDevice.of(json);
    }
}
