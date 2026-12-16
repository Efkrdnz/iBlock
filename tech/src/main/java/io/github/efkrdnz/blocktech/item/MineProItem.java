package io.github.efkrdnz.blocktech.item;

import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Equipment;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.world.World;

/**
 * The MinePro, a little action camera. Worn on the head (use it, or put it in the helmet slot),
 * it films what you see, phone screens and all. Used on a tamed pet, it straps to the pet's
 * head and you can watch and film from there.
 */
public class MineProItem extends Item implements Equipment {
    public MineProItem(Settings settings) {
        super(settings);
    }

    @Override
    public EquipmentSlot getSlotType() {
        return EquipmentSlot.HEAD;
    }

    @Override
    public RegistryEntry<SoundEvent> getEquipSound() {
        return SoundEvents.ITEM_ARMOR_EQUIP_LEATHER;
    }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        return equipAndSwap(this, world, user, hand);
    }

    @Override
    public void appendTooltip(ItemStack stack, TooltipContext context, java.util.List<Text> tooltip, TooltipType type) {
        tooltip.add(Text.translatable("item.blocktech.mine_pro.tip_wear").formatted(Formatting.GRAY));
        tooltip.add(Text.translatable("item.blocktech.mine_pro.tip_pet").formatted(Formatting.GRAY));
    }
}
