package io.github.efkrdnz.blockphone.item;

import net.fabricmc.fabric.api.gamerule.v1.GameRuleFactory;
import net.fabricmc.fabric.api.gamerule.v1.GameRuleRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.world.GameRules;

/**
 * Every player gets one phone the first time they join a world, so nobody has to find the
 * materials before they can use it. Gamerule {@code blockphoneStarterPhone} turns this off.
 * A tag on the player remembers that they had theirs, so dying or leaving doesn't give another.
 */
public final class StarterPhone {
    public static final GameRules.Key<GameRules.BooleanRule> ENABLED = GameRuleRegistry.register(
            "blockphoneStarterPhone", GameRules.Category.PLAYER, GameRuleFactory.createBooleanRule(true));
    static final String TAG = "blockphone.starter_phone";

    private StarterPhone() {
    }

    public static void register() {
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> give(handler.getPlayer()));
    }

    /** Gives the phone if this player never had one from us. Returns whether it did. */
    public static boolean give(ServerPlayerEntity player) {
        if (player.getCommandTags().contains(TAG) || !player.getServerWorld().getGameRules().getBoolean(ENABLED)) {
            return false;
        }
        player.addCommandTag(TAG);
        player.getInventory().offerOrDrop(new ItemStack(PhoneItems.PHONE));
        return true;
    }
}
