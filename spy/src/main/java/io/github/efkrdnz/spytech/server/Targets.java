package io.github.efkrdnz.spytech.server;

import com.google.gson.JsonObject;
import io.github.efkrdnz.blocktech.block.PrinterBlockEntity;
import io.github.efkrdnz.blocktech.block.SecurityCameraBlock;
import io.github.efkrdnz.blocktech.block.SecurityCameraBlockEntity;
import io.github.efkrdnz.blocktech.server.PetCams;
import io.github.efkrdnz.blocktech.server.TechData;
import io.github.efkrdnz.spytech.item.SpyItems;
import java.util.UUID;
import net.minecraft.block.ShapeContext;
import net.minecraft.entity.Entity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import org.jetbrains.annotations.Nullable;

/**
 * Things that can be hacked: other players' phones, security cameras, printers and the
 * MinePros on pets, and doors, trapdoors and fence gates. A target is looked up again from its kind and id each time it is used.
 */
public final class Targets {
    public static final String PLAYER = "player";
    public static final String CAMERA = "camera";
    public static final String PRINTER = "printer";
    public static final String MINEPRO = "minepro";
    /** Doors, trapdoors and fence gates: see {@link Doors}. */
    public static final String DOOR = "door";

    private Targets() {
    }

    /** A target as it is now: where it is, and whose it is. */
    public record Target(String kind, String id, ServerWorld world, Vec3d point, @Nullable BlockPos block,
                         UUID owner, String name, @Nullable Entity entity) {
    }

    /** Finds a target that is loaded right now, or null. */
    @Nullable
    public static Target find(MinecraftServer server, String kind, String id) {
        TechData tech = TechData.get(server);
        switch (kind) {
            case PLAYER -> {
                UUID uuid;
                try {
                    uuid = UUID.fromString(id);
                } catch (IllegalArgumentException e) {
                    return null;
                }
                ServerPlayerEntity player = SpyServer.player(server, uuid);
                if (player == null || player.isSpectator()) {
                    return null;
                }
                return new Target(kind, id, player.getServerWorld(), player.getEyePos(), null, uuid,
                        player.getGameProfile().getName(), player);
            }
            case CAMERA, PRINTER -> {
                TechData.Device device = tech.find(id);
                if (device == null || device.type != (kind.equals(CAMERA) ? TechData.Type.CAMERA : TechData.Type.PRINTER)) {
                    return null;
                }
                ServerWorld world = server.getWorld(device.dimension);
                if (world == null || !world.isChunkLoaded(ChunkPos.toLong(device.pos.getX() >> 4, device.pos.getZ() >> 4))) {
                    return null;
                }
                var block = world.getBlockEntity(device.pos);
                if (block instanceof SecurityCameraBlockEntity camera && kind.equals(CAMERA)) {
                    return new Target(kind, id, world, camera.lens(), device.pos, device.owner, device.name, null);
                }
                if (block instanceof PrinterBlockEntity && kind.equals(PRINTER)) {
                    return new Target(kind, id, world, Vec3d.ofCenter(device.pos), device.pos, device.owner, device.name, null);
                }
                return null;
            }
            case MINEPRO -> {
                if (!id.startsWith("pet|")) {
                    return null;
                }
                UUID pet;
                try {
                    pet = UUID.fromString(id.substring(4));
                } catch (IllegalArgumentException e) {
                    return null;
                }
                TechData.PetCam cam = tech.petCams.get(pet);
                Entity entity = cam == null ? null : PetCams.find(server, pet);
                if (entity == null || !(entity.getWorld() instanceof ServerWorld world)) {
                    return null;
                }
                return new Target(kind, id, world, entity.getEyePos(), null, cam.owner, cam.name, entity);
            }
            case DOOR -> {
                return Doors.find(server, id);
            }
            default -> {
                return null;
            }
        }
    }

    /**
     * Where a hack comes from: the hacker's phone, or a camera they control. Null when the
     * camera can't be used (not theirs, not hijacked, or too far to be loaded).
     */
    @Nullable
    public static Origin origin(ServerPlayerEntity hacker, @Nullable String via) {
        if (via == null || via.isEmpty()) {
            return new Origin(hacker.getServerWorld(), hacker.getEyePos(), null);
        }
        Target camera = find(hacker.getServer(), CAMERA, via);
        if (camera == null || !(camera.owner().equals(hacker.getUuid()) || Hacks.hasAccess(hacker.getUuid(), via))) {
            return null;
        }
        return new Origin(camera.world(), camera.point(), camera.block());
    }

    /** A place a hack starts from; {@code block} is the camera it goes through, if any. */
    public record Origin(ServerWorld world, Vec3d point, @Nullable BlockPos block) {
    }

    /** Whether nothing solid stands between the hacker (or their camera) and the target. */
    public static boolean inSight(Origin origin, Target target) {
        if (origin.world() != target.world()) {
            return false;
        }
        Vec3d from = origin.point();
        Vec3d to = target.point();
        Vec3d step = to.subtract(from);
        if (step.lengthSquared() < 0.01) {
            return true;
        }
        if (origin.block() != null) {
            from = from.add(step.normalize().multiply(0.3)); // out of the camera's own block
        }
        BlockHitResult hit = origin.world().raycast(new RaycastContext(from, to, RaycastContext.ShapeType.COLLIDER,
                RaycastContext.FluidHandling.NONE, ShapeContext.absent()));
        return hit.getType() == HitResult.Type.MISS
                || (target.block() != null && hit.getBlockPos().equals(target.block()))
                || (target.kind().equals(DOOR) && hit.getBlockPos().equals(target.block().up()))
                || (origin.block() != null && hit.getBlockPos().equals(origin.block()));
    }

    public static boolean inRange(Origin origin, Target target, double range) {
        return origin.world() == target.world() && origin.point().squaredDistanceTo(target.point()) <= range * range;
    }

    /** Whether the target's owner carries a Firewall Chip (only phones are protected). */
    public static boolean firewalled(MinecraftServer server, Target target) {
        if (!target.kind().equals(PLAYER)) {
            return false;
        }
        ServerPlayerEntity player = SpyServer.player(server, target.owner());
        return player != null && SpyItems.carries(player, SpyItems.FIREWALL_CHIP);
    }

    /**
     * The target as GhostNet sees it. Cameras and MinePros use the same fields as BlockTech's
     * device list, so the phone can open their feeds.
     */
    public static JsonObject describe(ServerPlayerEntity hacker, Target target) {
        JsonObject json = new JsonObject();
        json.addProperty("kind", target.kind());
        json.addProperty("id", target.id());
        json.addProperty("name", target.name());
        json.addProperty("mine", target.owner().equals(hacker.getUuid()));
        json.addProperty("dim", target.world().getRegistryKey().getValue().toString());
        TechData tech = TechData.get(hacker.getServer());
        switch (target.kind()) {
            case PLAYER -> {
                json.addProperty("type", "phone");
                json.addProperty("entity", target.entity().getId());
                json.addProperty("bugged", SpyData.get(hacker.getServer()).bugged(hacker.getUuid(), target.owner()));
                putPos(json, target.entity().getBlockPos());
            }
            case CAMERA -> {
                SecurityCameraBlockEntity camera = (SecurityCameraBlockEntity) target.world().getBlockEntity(target.block());
                json.addProperty("type", "camera");
                json.addProperty("owner", tech.ownerName(target.owner()));
                json.addProperty("online", true);
                json.addProperty("facing", camera.getCachedState().get(SecurityCameraBlock.FACING).asString());
                json.addProperty("yaw", camera.yaw());
                json.addProperty("pitch", camera.pitch());
                json.addProperty("alerts", camera.alerts());
                json.addProperty("access", Hacks.accessSeconds(hacker.getUuid(), target.id()));
                json.addProperty("jammed", Hacks.jamSeconds(target.id()));
                putPos(json, target.block());
            }
            case PRINTER -> {
                PrinterBlockEntity printer = (PrinterBlockEntity) target.world().getBlockEntity(target.block());
                json.addProperty("type", "printer");
                json.addProperty("owner", tech.ownerName(target.owner()));
                json.addProperty("online", true);
                json.addProperty("paper", printer.paper());
                json.addProperty("ink", printer.ink());
                putPos(json, target.block());
            }
            case MINEPRO -> {
                json.addProperty("type", "minepro");
                json.addProperty("owner", tech.ownerName(target.owner()));
                json.addProperty("online", true);
                json.addProperty("entity", target.entity().getId());
                json.addProperty("access", Hacks.accessSeconds(hacker.getUuid(), target.id()));
                putPos(json, target.entity().getBlockPos());
            }
            case DOOR -> {
                var state = target.world().getBlockState(target.block());
                json.addProperty("type", "door");
                json.addProperty("shape", Doors.shape(state));
                json.addProperty("open", Doors.isOpen(state));
                json.addProperty("locked", Doors.lockSeconds(target.id()));
                json.addProperty("mine", false);
                putPos(json, target.block());
            }
            default -> {
            }
        }
        return json;
    }

    private static void putPos(JsonObject json, BlockPos pos) {
        json.addProperty("x", pos.getX());
        json.addProperty("y", pos.getY());
        json.addProperty("z", pos.getZ());
    }
}
