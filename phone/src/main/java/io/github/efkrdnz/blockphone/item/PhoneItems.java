package io.github.efkrdnz.blockphone.item;

import io.github.efkrdnz.blockphone.BlockPhone;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroup;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.text.Text;

public final class PhoneItems {
    public static final Item PHONE = Registry.register(
            Registries.ITEM, BlockPhone.id("phone"), new PhoneItem(new Item.Settings().maxCount(1)));

    /** BlockPhone's own creative tab. Only the base mod's items: add-ons keep theirs in vanilla's tabs. */
    public static final ItemGroup TAB = Registry.register(Registries.ITEM_GROUP, BlockPhone.id("phone"),
            FabricItemGroup.builder()
                    .icon(() -> new ItemStack(PHONE))
                    .displayName(Text.translatable("itemGroup.blockphone"))
                    .entries((context, entries) -> entries.add(PHONE))
                    .build());

    private PhoneItems() {
    }

    /** Called once from the mod initializer; loading this class registers the items and the tab. */
    public static void register() {
    }
}
