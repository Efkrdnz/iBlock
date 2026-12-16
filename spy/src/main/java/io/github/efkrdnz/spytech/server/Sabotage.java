package io.github.efkrdnz.spytech.server;

import com.google.gson.JsonObject;
import io.github.efkrdnz.blockphone.item.PhoneItems;
import io.github.efkrdnz.blocktech.server.PetCams;
import io.github.efkrdnz.blocktech.server.TechData;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

/**
 * Hacks that wreck things. Self-destruct: after the hack a device sparks and beeps for a few
 * seconds, then blows up. A bugged phone overheats instead: its owner is warned and can throw
 * it away before it goes off. Paper storm: a printer prints junk until it runs dry.
 */
public final class Sabotage {
    /** A device or phone about to blow. */
    private static final class Fuse {
        final String kind;
        final String id;
        final UUID hacker;
        final int total;
        int left;

        Fuse(String kind, String id, UUID hacker, int ticks) {
            this.kind = kind;
            this.id = id;
            this.hacker = hacker;
            this.total = ticks;
            this.left = ticks;
        }
    }

    /** A printer printing junk until it is empty. */
    private static final class Storm {
        final String id;
        int pages;
        int wait;

        Storm(String id) {
            this.id = id;
        }
    }

    private static final List<Fuse> fuses = new ArrayList<>();
    private static final List<Storm> storms = new ArrayList<>();

    private Sabotage() {
    }

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(Sabotage::tick);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> reset());
    }

    public static boolean armed(String id) {
        for (Fuse fuse : fuses) {
            if (fuse.id.equals(id)) {
                return true;
            }
        }
        return false;
    }

    public static boolean storming(String id) {
        for (Storm storm : storms) {
            if (storm.id.equals(id)) {
                return true;
            }
        }
        return false;
    }

    /** Lights the fuse. A phone's owner is told to get rid of it. */
    public static void arm(MinecraftServer server, Targets.Target target, UUID hacker) {
        if (armed(target.id())) {
            return;
        }
        SpyConfig config = SpyConfig.get();
        boolean phone = target.kind().equals(Targets.PLAYER);
        int ticks = config.ticks(phone ? config.phoneFuseSeconds : config.fuseSeconds);
        fuses.add(new Fuse(target.kind(), target.id(), hacker, ticks));
        if (phone) {
            JsonObject warning = new JsonObject();
            warning.addProperty("ticks", ticks);
            Hacks.send(SpyServer.player(server, target.owner()), "overheat", warning);
        }
        target.world().playSound(null, target.point().x, target.point().y, target.point().z,
                SoundEvents.BLOCK_BEACON_DEACTIVATE, SoundCategory.BLOCKS, 1f, 1.8f);
    }

    /** Who set this device or phone to blow, or null when it isn't counting down. */
    @Nullable
    public static UUID armedBy(String id) {
        for (Fuse fuse : fuses) {
            if (fuse.id.equals(id)) {
                return fuse.hacker;
            }
        }
        return null;
    }

    /** The phone's owner won the fight: the phone cools down and nothing happens. */
    static void defuse(MinecraftServer server, String id) {
        Fuse fuse = null;
        for (Fuse f : fuses) {
            if (f.id.equals(id)) {
                fuse = f;
            }
        }
        if (fuse == null) {
            return;
        }
        fuses.remove(fuse);
        ServerPlayerEntity victim = SpyServer.player(server, UUID.fromString(id));
        JsonObject end = new JsonObject();
        end.addProperty("exploded", false);
        end.addProperty("defused", true);
        Hacks.send(victim, "overheat_end", end);
        JsonObject boom = new JsonObject();
        boom.addProperty("kind", fuse.kind);
        boom.addProperty("name", victim == null ? "" : victim.getGameProfile().getName());
        boom.addProperty("fizzled", true);
        boom.addProperty("defused", true);
        Hacks.send(SpyServer.player(server, fuse.hacker), "boom", boom);
        if (victim != null) {
            victim.getServerWorld().playSound(null, victim.getX(), victim.getEyeY(), victim.getZ(),
                    SoundEvents.BLOCK_FIRE_EXTINGUISH, SoundCategory.PLAYERS, 0.8f, 1.4f);
        }
    }

    /** The phone's owner lost the fight: it goes off on the next tick. */
    static void rush(String id) {
        for (Fuse fuse : fuses) {
            if (fuse.id.equals(id)) {
                fuse.left = 1;
            }
        }
    }

    static void storm(Targets.Target target) {
        if (!storming(target.id())) {
            storms.add(new Storm(target.id()));
        }
    }

    private static void tick(MinecraftServer server) {
        if (!fuses.isEmpty()) {
            Iterator<Fuse> it = new ArrayList<>(fuses).iterator();
            while (it.hasNext()) {
                Fuse fuse = it.next();
                Targets.Target target = Targets.find(server, fuse.kind, fuse.id);
                if (target == null) {
                    // Broken, unloaded, or its owner left: nothing left to blow up.
                    fuses.remove(fuse);
                    continue;
                }
                if (Firewall.holdsFuse(fuse.id)) {
                    // Its owner is fighting it: the count stands still, the sparks don't.
                    fizz(server, fuse, target);
                    continue;
                }
                fuse.left--;
                if (fuse.left <= 0) {
                    fuses.remove(fuse);
                    detonate(server, fuse, target);
                } else {
                    fizz(server, fuse, target);
                }
            }
        }
        if (!storms.isEmpty()) {
            Iterator<Storm> it = storms.iterator();
            while (it.hasNext()) {
                Storm storm = it.next();
                if (--storm.wait > 0) {
                    continue;
                }
                Targets.Target target = Targets.find(server, Targets.PRINTER, storm.id);
                if (target == null || storm.pages >= SpyConfig.get().stormPages || !Hacks.junk(target)) {
                    it.remove();
                    continue;
                }
                storm.pages++;
                storm.wait = 12;
            }
        }
    }

    /** Sparks, smoke and a beep that speeds up. */
    private static void fizz(MinecraftServer server, Fuse fuse, Targets.Target target) {
        ServerWorld world = target.world();
        Vec3d at = where(server, fuse, target);
        if (fuse.left % 2 == 0) {
            world.spawnParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, 3, 0.2, 0.2, 0.2, 0.05);
            world.spawnParticles(ParticleTypes.SMOKE, at.x, at.y, at.z, 1, 0.1, 0.1, 0.1, 0.01);
        }
        int every = fuse.left > 40 ? 10 : fuse.left > 15 ? 5 : 3;
        if (fuse.left % every == 0) {
            float pitch = 1.2f + 0.8f * (1 - (float) fuse.left / fuse.total);
            world.playSound(null, at.x, at.y, at.z, SoundEvents.BLOCK_NOTE_BLOCK_BIT.value(), SoundCategory.BLOCKS, 1.2f, pitch);
        }
    }

    /** Where the bang will be: the device, or the phone (in a pocket or on the ground). */
    private static Vec3d where(MinecraftServer server, Fuse fuse, Targets.Target target) {
        if (fuse.kind.equals(Targets.PLAYER)) {
            ServerPlayerEntity victim = (ServerPlayerEntity) target.entity();
            if (!carriesPhone(victim)) {
                ItemEntity dropped = droppedPhone(victim);
                if (dropped != null) {
                    return dropped.getPos().add(0, 0.25, 0);
                }
            }
            return victim.getPos().add(0, 1, 0);
        }
        return target.point();
    }

    private static void detonate(MinecraftServer server, Fuse fuse, Targets.Target target) {
        SpyConfig config = SpyConfig.get();
        ServerWorld world = target.world();
        @Nullable ServerPlayerEntity hacker = SpyServer.player(server, fuse.hacker);
        JsonObject boom = new JsonObject();
        boom.addProperty("kind", target.kind());
        boom.addProperty("name", target.name());
        switch (target.kind()) {
            case Targets.CAMERA, Targets.PRINTER -> {
                Vec3d at = Vec3d.ofCenter(target.block());
                // Removing the block also takes it off its owner's device list.
                world.removeBlock(target.block(), false);
                explode(world, hacker, at, (float) config.overloadPower, config.overloadBreaksBlocks);
                Hacks.logDevice(server, target, "destroyed");
            }
            case Targets.MINEPRO -> {
                Entity pet = target.entity();
                TechData data = TechData.get(server);
                data.petCams.remove(pet.getUuid());
                data.markDirty();
                PetCams.sync(server, true);
                explode(world, hacker, pet.getEyePos(), (float) config.mineProPower, false);
                Hacks.logDevice(server, target, "destroyed");
            }
            case Targets.PLAYER -> {
                ServerPlayerEntity victim = (ServerPlayerEntity) target.entity();
                JsonObject end = new JsonObject();
                Vec3d at = null;
                if (takePhone(victim)) {
                    at = victim.getPos().add(0, 1, 0);
                } else {
                    ItemEntity dropped = droppedPhone(victim);
                    if (dropped != null) {
                        at = dropped.getPos();
                        dropped.discard();
                    }
                }
                if (at == null) {
                    // They put it somewhere we can't find: it just dies quietly.
                    end.addProperty("exploded", false);
                    Hacks.send(victim, "overheat_end", end);
                    boom.addProperty("fizzled", true);
                    Hacks.send(hacker, "boom", boom);
                    return;
                }
                explode(world, hacker, at, (float) config.phoneBlastPower, config.overloadBreaksBlocks);
                end.addProperty("exploded", true);
                Hacks.send(victim, "overheat_end", end);
                // A phone in pieces carries no bugs.
                SpyData data = SpyData.get(server);
                for (UUID bugger : data.buggedBy(victim.getUuid())) {
                    data.removeBug(bugger, victim.getUuid());
                }
                data.log(victim.getUuid(), new SpyData.LogEntry(System.currentTimeMillis(), "phone_blown", "", ""));
            }
            default -> {
                return;
            }
        }
        Hacks.send(hacker, "boom", boom);
    }

    private static void explode(ServerWorld world, @Nullable ServerPlayerEntity hacker, Vec3d at, float power, boolean breakBlocks) {
        world.createExplosion(null, world.getDamageSources().explosion(null, hacker), null, at.x, at.y, at.z, power, false,
                breakBlocks ? World.ExplosionSourceType.TNT : World.ExplosionSourceType.NONE);
    }

    private static boolean carriesPhone(ServerPlayerEntity player) {
        PlayerInventory inventory = player.getInventory();
        for (int i = 0; i < inventory.size(); i++) {
            if (inventory.getStack(i).isOf(PhoneItems.PHONE)) {
                return true;
            }
        }
        return false;
    }

    /** Takes one phone out of the player's inventory. False when they have none. */
    private static boolean takePhone(ServerPlayerEntity player) {
        PlayerInventory inventory = player.getInventory();
        for (int i = 0; i < inventory.size(); i++) {
            ItemStack stack = inventory.getStack(i);
            if (stack.isOf(PhoneItems.PHONE)) {
                stack.decrement(1);
                inventory.markDirty();
                return true;
            }
        }
        return false;
    }

    /** The phone this player threw away, if it is lying nearby. */
    @Nullable
    private static ItemEntity droppedPhone(ServerPlayerEntity player) {
        ItemEntity best = null;
        double bestDistance = Double.MAX_VALUE;
        Box area = player.getBoundingBox().expand(24);
        for (ItemEntity item : player.getWorld().getEntitiesByClass(ItemEntity.class, area,
                item -> item.getStack().isOf(PhoneItems.PHONE) && player == item.getOwner())) {
            double d = item.squaredDistanceTo(player);
            if (d < bestDistance) {
                best = item;
                bestDistance = d;
            }
        }
        return best;
    }

    /** For tests: forgets every fuse and storm. */
    public static void reset() {
        fuses.clear();
        storms.clear();
    }
}
