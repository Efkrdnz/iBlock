package io.github.efkrdnz.spytech.server;

import com.google.gson.JsonObject;
import io.github.efkrdnz.blockphone.item.PhoneItems;
import io.github.efkrdnz.spytech.item.SpyItems;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

/**
 * GhostNet isn't in the App Store. To get it you jailbreak your phone: use a GhostNet Chip
 * while you carry a phone, and the chip is used up. Until then your phone only has the
 * Security app (bug scan and security log). Hacks still need a chip in your inventory.
 */
public final class Jailbreak {
    private Jailbreak() {
    }

    public static void register() {
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> sync(handler.getPlayer(), false));
    }

    /** Whether this player may run GhostNet. */
    public static boolean has(ServerPlayerEntity player) {
        return !SpyConfig.get().requireJailbreak || SpyData.get(player.getServer()).jailbroken.contains(player.getUuid());
    }

    /** Using a GhostNet Chip: jailbreaks the phone you carry. Server side. */
    public static void use(ServerPlayerEntity player, ItemStack chip) {
        if (has(player)) {
            player.sendMessage(Text.translatable(SpyConfig.get().requireJailbreak
                    ? "spytech.jailbreak.already" : "spytech.jailbreak.not_needed"), true);
            return;
        }
        if (!SpyItems.carries(player, PhoneItems.PHONE)) {
            player.sendMessage(Text.translatable("spytech.jailbreak.no_phone").formatted(Formatting.RED), true);
            return;
        }
        SpyData data = SpyData.get(player.getServer());
        data.jailbroken.add(player.getUuid());
        data.markDirty();
        if (!player.getAbilities().creativeMode) {
            chip.decrement(1);
        }
        player.getServerWorld().playSound(null, player.getBlockPos(), SoundEvents.BLOCK_BEACON_POWER_SELECT,
                SoundCategory.PLAYERS, 0.8f, 1.6f);
        player.sendMessage(Text.translatable("spytech.jailbreak.done").formatted(Formatting.GREEN), false);
        sync(player, true);
    }

    /** Tells the player's phone whether it has GhostNet; {@code fresh} when it just got it. */
    static void sync(ServerPlayerEntity player, boolean fresh) {
        JsonObject body = new JsonObject();
        body.addProperty("on", has(player));
        body.addProperty("fresh", fresh);
        Hacks.send(player, "jailbreak", body);
    }

    /** For tests: undoes every jailbreak. */
    public static void reset(net.minecraft.server.MinecraftServer server) {
        SpyData.get(server).jailbroken.clear();
    }
}
