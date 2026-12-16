package io.github.efkrdnz.spytech.item;

import io.github.efkrdnz.spytech.SpyTech;
import java.util.List;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.item.ItemStack;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import io.github.efkrdnz.spytech.server.Jailbreak;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Hand;
import net.minecraft.util.Rarity;
import net.minecraft.util.TypedActionResult;
import net.minecraft.world.World;

/** The chips and the uplink. None does anything in your hand: it's enough to carry one. */
public final class SpyItems {
    /** Lets your phone run GhostNet's hacks. */
    public static final Item GHOSTNET_CHIP = new Chip(new Item.Settings().maxCount(1).rarity(Rarity.RARE), "ghostnet_chip") {
        @Override
        public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
            ItemStack stack = user.getStackInHand(hand);
            if (user instanceof ServerPlayerEntity player) {
                Jailbreak.use(player, stack);
            }
            return TypedActionResult.success(stack, world.isClient());
        }
    };
    /** Slows hacks against your phone and shows you who is behind them. */
    public static final Item FIREWALL_CHIP = new Chip(new Item.Settings().maxCount(1).rarity(Rarity.UNCOMMON), "firewall_chip");

    /** Lets GhostNet call in satellite strikes. */
    public static final Item SATELLITE_UPLINK = new Chip(new Item.Settings().maxCount(1).rarity(Rarity.EPIC), "satellite_uplink");

    private SpyItems() {
    }

    public static void register() {
        Registry.register(Registries.ITEM, SpyTech.id("ghostnet_chip"), GHOSTNET_CHIP);
        Registry.register(Registries.ITEM, SpyTech.id("firewall_chip"), FIREWALL_CHIP);
        Registry.register(Registries.ITEM, SpyTech.id("satellite_uplink"), SATELLITE_UPLINK);
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.TOOLS).register(entries -> {
            entries.add(GHOSTNET_CHIP);
            entries.add(FIREWALL_CHIP);
            entries.add(SATELLITE_UPLINK);
        });
    }

    /** Whether this player carries the item anywhere in their inventory. */
    public static boolean carries(PlayerEntity player, Item item) {
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.size(); i++) {
            if (inventory.getStack(i).isOf(item)) {
                return true;
            }
        }
        return false;
    }

    private static class Chip extends Item {
        private final String key;

        Chip(Settings settings, String key) {
            super(settings);
            this.key = key;
        }

        @Override
        public void appendTooltip(ItemStack stack, TooltipContext context, List<Text> tooltip, TooltipType type) {
            tooltip.add(Text.translatable("item.spytech." + key + ".tooltip").formatted(Formatting.GRAY));
            tooltip.add(Text.translatable("item.spytech." + key + ".tooltip2").formatted(Formatting.DARK_GRAY));
            if (this == GHOSTNET_CHIP) {
                tooltip.add(Text.translatable("item.spytech.ghostnet_chip.tooltip3").formatted(Formatting.DARK_GRAY));
            }
        }
    }
}
