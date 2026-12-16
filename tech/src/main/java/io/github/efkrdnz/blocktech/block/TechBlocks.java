package io.github.efkrdnz.blocktech.block;

import io.github.efkrdnz.blocktech.BlockTech;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.MapColor;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.sound.BlockSoundGroup;

public final class TechBlocks {
    public static final Block SECURITY_CAMERA = Registry.register(Registries.BLOCK, BlockTech.id("security_camera"),
            new SecurityCameraBlock(AbstractBlock.Settings.create()
                    .mapColor(MapColor.WHITE_GRAY)
                    .strength(2.0f, 6.0f)
                    .requiresTool()
                    .sounds(BlockSoundGroup.METAL)
                    .nonOpaque()));
    public static final Block PRINTER = Registry.register(Registries.BLOCK, BlockTech.id("printer"),
            new PrinterBlock(AbstractBlock.Settings.create()
                    .mapColor(MapColor.WHITE_GRAY)
                    .strength(2.5f, 6.0f)
                    .requiresTool()
                    .sounds(BlockSoundGroup.METAL)
                    .nonOpaque()));

    public static final Item SECURITY_CAMERA_ITEM = Registry.register(Registries.ITEM, BlockTech.id("security_camera"),
            new BlockItem(SECURITY_CAMERA, new Item.Settings()));
    public static final Item PRINTER_ITEM = Registry.register(Registries.ITEM, BlockTech.id("printer"),
            new BlockItem(PRINTER, new Item.Settings()));

    public static final Item MINE_PRO = Registry.register(Registries.ITEM, BlockTech.id("mine_pro"),
            new io.github.efkrdnz.blocktech.item.MineProItem(new Item.Settings().maxCount(1)));

    public static final BlockEntityType<SecurityCameraBlockEntity> SECURITY_CAMERA_ENTITY = Registry.register(
            Registries.BLOCK_ENTITY_TYPE, BlockTech.id("security_camera"),
            BlockEntityType.Builder.create(SecurityCameraBlockEntity::new, SECURITY_CAMERA).build(null));
    public static final BlockEntityType<PrinterBlockEntity> PRINTER_ENTITY = Registry.register(
            Registries.BLOCK_ENTITY_TYPE, BlockTech.id("printer"),
            BlockEntityType.Builder.create(PrinterBlockEntity::new, PRINTER).build(null));

    private TechBlocks() {
    }

    /** Called once from the mod initializer; loading this class registers everything. */
    public static void register() {
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.REDSTONE).register(entries -> {
            entries.add(SECURITY_CAMERA_ITEM);
            entries.add(PRINTER_ITEM);
        });
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.TOOLS).register(entries -> entries.add(MINE_PRO));
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.FUNCTIONAL).register(entries -> {
            entries.add(SECURITY_CAMERA_ITEM);
            entries.add(PRINTER_ITEM);
        });
    }
}
