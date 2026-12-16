package io.github.efkrdnz.blockbank.block;

import io.github.efkrdnz.blockbank.BlockBank;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.MapColor;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.sound.BlockSoundGroup;

public final class BankBlocks {
    public static final Block ATM = Registry.register(Registries.BLOCK, BlockBank.id("atm"),
            new AtmBlock(AbstractBlock.Settings.create()
                    .mapColor(MapColor.IRON_GRAY)
                    .strength(3.5f, 6.0f)
                    .requiresTool()
                    .sounds(BlockSoundGroup.METAL)
                    .luminance(state -> 4)));
    public static final Item ATM_ITEM = Registry.register(Registries.ITEM, BlockBank.id("atm"),
            new BlockItem(ATM, new Item.Settings()));

    private BankBlocks() {
    }

    /** Called once from the mod initializer; loading this class registers the blocks. */
    public static void register() {
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.FUNCTIONAL).register(entries -> entries.add(ATM_ITEM));
    }
}
