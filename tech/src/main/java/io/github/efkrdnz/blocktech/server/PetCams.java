package io.github.efkrdnz.blocktech.server;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.github.efkrdnz.blocktech.block.TechBlocks;
import io.github.efkrdnz.blocktech.net.TechPayloads;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.Tameable;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import org.jetbrains.annotations.Nullable;

/**
 * MinePros on pets. Use one on a tamed pet you own to strap it on; sneak and use an empty hand
 * on the pet to take it off. If the pet dies, the MinePro drops. Players are told which
 * entities near them wear one, so everyone sees the camera on the pet.
 */
public final class PetCams {
    /** What each player was last told, so unchanged lists aren't sent again. */
    private static final Map<UUID, String> lastSent = new HashMap<>();

    private PetCams() {
    }

    public static void register() {
        UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
            if (world.isClient() || hand != Hand.MAIN_HAND || !(player instanceof ServerPlayerEntity serverPlayer)) {
                // Answer on the client too, so the pet doesn't also sit down.
                return world.isClient() && wouldHandle(player, entity) ? ActionResult.SUCCESS : ActionResult.PASS;
            }
            ItemStack held = player.getMainHandStack();
            if (held.isOf(TechBlocks.MINE_PRO)) {
                return attach(serverPlayer, entity, held);
            }
            if (held.isEmpty() && player.isSneaking()) {
                return detach(serverPlayer, entity);
            }
            return ActionResult.PASS;
        });
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity.getWorld() instanceof ServerWorld world) {
                TechData data = TechData.get(world.getServer());
                if (data.petCams.remove(entity.getUuid()) != null) {
                    data.markDirty();
                    entity.dropStack(new ItemStack(TechBlocks.MINE_PRO));
                }
            }
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTicks() % 20 == 5) {
                sync(server, false);
            }
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> lastSent.remove(handler.getPlayer().getUuid()));
    }

    private static boolean wouldHandle(PlayerEntity player, Entity entity) {
        ItemStack held = player.getMainHandStack();
        return (held.isOf(TechBlocks.MINE_PRO) && ownedPet(player, entity))
                || (held.isEmpty() && player.isSneaking() && ownedPet(player, entity) && entity.getWorld().isClient()
                && io.github.efkrdnz.blocktech.BlockTech.clientPetCams.test(entity.getId()));
    }

    public static boolean ownedPet(PlayerEntity player, Entity entity) {
        return entity instanceof Tameable pet && entity instanceof LivingEntity
                && player.getUuid().equals(pet.getOwnerUuid());
    }

    /** Straps a MinePro to the pet. Public for tests. */
    public static ActionResult attach(ServerPlayerEntity player, Entity entity, ItemStack held) {
        if (!ownedPet(player, entity)) {
            player.sendMessage(Text.translatable("tech.blocktech.minepro.not_pet"), true);
            return ActionResult.FAIL;
        }
        TechData data = TechData.get(player.getServer());
        if (data.petCams.containsKey(entity.getUuid())) {
            player.sendMessage(Text.translatable("tech.blocktech.minepro.already"), true);
            return ActionResult.FAIL;
        }
        String name = Text.translatable("tech.blocktech.minepro.pet_name", entity.getName()).getString();
        data.petCams.put(entity.getUuid(), new TechData.PetCam(player.getUuid(), TechServer.cleanName(name)));
        data.markDirty();
        held.decrementUnlessCreative(1, player);
        entity.getWorld().playSound(null, entity.getBlockPos(), SoundEvents.ITEM_ARMOR_EQUIP_LEATHER.value(),
                SoundCategory.NEUTRAL, 1f, 1.2f);
        player.sendMessage(Text.translatable("tech.blocktech.minepro.attached", entity.getName()), true);
        sync(player.getServer(), true);
        return ActionResult.SUCCESS;
    }

    /** Takes the MinePro off the pet and gives it back. Public for tests. */
    public static ActionResult detach(ServerPlayerEntity player, Entity entity) {
        TechData data = TechData.get(player.getServer());
        TechData.PetCam cam = data.petCams.get(entity.getUuid());
        if (cam == null || !cam.owner.equals(player.getUuid())) {
            return ActionResult.PASS;
        }
        data.petCams.remove(entity.getUuid());
        data.markDirty();
        player.getInventory().offerOrDrop(new ItemStack(TechBlocks.MINE_PRO));
        player.sendMessage(Text.translatable("tech.blocktech.minepro.detached", entity.getName()), true);
        sync(player.getServer(), true);
        return ActionResult.SUCCESS;
    }

    /** The pet wearing this MinePro, if it is loaded anywhere. */
    @Nullable
    public static Entity find(MinecraftServer server, UUID pet) {
        for (ServerWorld world : server.getWorlds()) {
            Entity entity = world.getEntity(pet);
            if (entity != null) {
                return entity;
            }
        }
        return null;
    }

    /** Tells each player which entities in their world wear a MinePro. */
    public static void sync(MinecraftServer server, boolean force) {
        TechData data = TechData.get(server);
        Map<ServerWorld, JsonArray> perWorld = new HashMap<>();
        for (ServerWorld world : server.getWorlds()) {
            JsonArray ids = new JsonArray();
            for (UUID pet : data.petCams.keySet()) {
                Entity entity = world.getEntity(pet);
                if (entity != null) {
                    ids.add(entity.getId());
                }
            }
            perWorld.put(world, ids);
        }
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            if (!ServerPlayNetworking.canSend(player, TechPayloads.Event.ID)) {
                continue;
            }
            JsonObject json = new JsonObject();
            json.add("ids", perWorld.getOrDefault(player.getServerWorld(), new JsonArray()));
            String text = json.toString();
            if (force || !text.equals(lastSent.get(player.getUuid()))) {
                lastSent.put(player.getUuid(), text);
                ServerPlayNetworking.send(player, new TechPayloads.Event("pet_cams", text));
            }
        }
    }
}
