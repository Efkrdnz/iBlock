package io.github.efkrdnz.blocktech.server;

import com.google.gson.JsonObject;
import io.github.efkrdnz.blocktech.block.SecurityCameraBlockEntity;
import io.github.efkrdnz.blocktech.net.TechPayloads;
import io.github.efkrdnz.blocktech.server.TechData.Device;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.ShapeContext;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import org.jetbrains.annotations.Nullable;

/**
 * Cameras with alerts on watch for monsters and for players other than their owner. When one
 * walks into view, the owner's phone gets a notification (at most every 30 seconds per camera).
 */
public final class MotionAlerts {
    public static final double RANGE = 16;
    /** Half the camera's field of view, in degrees. */
    public static final double HALF_ANGLE = 40;
    private static final long COOLDOWN_TICKS = 30 * 20;
    private static final Map<String, Long> lastAlert = new HashMap<>();

    private MotionAlerts() {
    }

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTicks() % 20 == 0) {
                scan(server);
            }
        });
    }

    private static void scan(MinecraftServer server) {
        TechData data = TechData.get(server);
        long now = server.getOverworld().getTime();
        for (ServerWorld world : server.getWorlds()) {
            for (Device device : data.in(world.getRegistryKey(), TechData.Type.CAMERA)) {
                Long last = lastAlert.get(device.id());
                if (last != null && now - last < COOLDOWN_TICKS && now >= last) {
                    continue;
                }
                ServerPlayerEntity owner = server.getPlayerManager().getPlayer(device.owner);
                if (owner == null) {
                    continue;
                }
                if (!world.isChunkLoaded(ChunkPos.toLong(device.pos.getX() >> 4, device.pos.getZ() >> 4))
                        || !(world.getBlockEntity(device.pos) instanceof SecurityCameraBlockEntity camera)
                        || !camera.alerts()
                        || io.github.efkrdnz.blocktech.TechHooks.alertsMuted.test(device.id())) {
                    continue;
                }
                LivingEntity seen = spot(world, camera, device);
                if (seen != null) {
                    lastAlert.put(device.id(), now);
                    JsonObject body = new JsonObject();
                    body.addProperty("id", device.id());
                    body.addProperty("camera", device.name);
                    body.addProperty("what", seen instanceof PlayerEntity player
                            ? player.getGameProfile().getName() : seen.getType().getName().getString());
                    body.addProperty("player", seen instanceof PlayerEntity);
                    ServerPlayNetworking.send(owner, new TechPayloads.Event("motion", body.toString()));
                }
            }
        }
    }

    /** The first monster or stranger the camera can see, if any. Public for tests. */
    @Nullable
    public static LivingEntity spot(ServerWorld world, SecurityCameraBlockEntity camera, Device device) {
        Vec3d look = Vec3d.fromPolar(camera.pitch(), camera.yaw());
        Vec3d lens = camera.lens().add(look.multiply(0.15));
        double minDot = Math.cos(Math.toRadians(HALF_ANGLE));
        Box area = new Box(lens, lens).expand(RANGE);
        for (LivingEntity entity : world.getEntitiesByClass(LivingEntity.class, area, LivingEntity::isAlive)) {
            boolean stranger = entity instanceof PlayerEntity player
                    && !player.isSpectator() && !player.getUuid().equals(device.owner);
            if (!stranger && !(entity instanceof Monster)) {
                continue;
            }
            Vec3d target = entity.getPos().add(0, entity.getHeight() * 0.6, 0);
            Vec3d to = target.subtract(lens);
            double distance = to.length();
            if (distance > RANGE || distance < 0.01 || to.multiply(1 / distance).dotProduct(look) < minDot) {
                continue;
            }
            HitResult hit = world.raycast(new RaycastContext(lens, target, RaycastContext.ShapeType.VISUAL,
                    RaycastContext.FluidHandling.NONE, ShapeContext.absent()));
            if (hit.getType() == HitResult.Type.MISS) {
                return entity;
            }
        }
        return null;
    }
}
