package io.github.efkrdnz.blockbank.mixin;

import io.github.efkrdnz.blockbank.pay.PhonePay;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.MerchantScreenHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.ScreenHandlerType;
import net.minecraft.screen.slot.Slot;
import net.minecraft.village.MerchantInventory;
import net.minecraft.village.TradeOffer;
import net.minecraft.village.TradeOfferList;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Keeps paying by phone while browsing trades: picking another trade normally puts the slots
 * back in the inventory and fills them with emeralds. If a phone was in a slot and the new
 * trade costs emeralds, the phone goes back into the first slot instead. Runs the same on the
 * client and the server, so both agree on the slots.
 */
@Mixin(MerchantScreenHandler.class)
public abstract class MerchantScreenHandlerMixin extends ScreenHandler {
    /** Player inventory slots of the merchant screen (after the two inputs and the output). */
    @Unique
    private static final int INVENTORY_START = 3;
    @Unique
    private static final int INVENTORY_END = 39;

    @Shadow
    @Final
    private MerchantInventory merchantInventory;

    @Unique
    private boolean blockbank$hadPhone;

    protected MerchantScreenHandlerMixin(ScreenHandlerType<?> type, int syncId) {
        super(type, syncId);
    }

    @Shadow
    public abstract TradeOfferList getRecipes();

    @Inject(method = "switchTo", at = @At("HEAD"))
    private void blockbank$rememberPhone(int recipeIndex, CallbackInfo ci) {
        blockbank$hadPhone = PhonePay.isPhone(merchantInventory.getStack(0)) || PhonePay.isPhone(merchantInventory.getStack(1));
    }

    @Inject(method = "switchTo", at = @At("TAIL"))
    private void blockbank$putPhoneBack(int recipeIndex, CallbackInfo ci) {
        if (!blockbank$hadPhone) {
            return;
        }
        blockbank$hadPhone = false;
        TradeOfferList offers = getRecipes();
        if (recipeIndex < 0 || recipeIndex >= offers.size()) {
            return;
        }
        TradeOffer offer = offers.get(recipeIndex);
        if (!offer.getDisplayedFirstBuyItem().isOf(Items.EMERALD) || PhonePay.isPhone(merchantInventory.getStack(0))) {
            return;
        }
        // Emeralds the autofill put in the slot go back to the inventory.
        ItemStack filled = merchantInventory.getStack(0);
        if (!filled.isEmpty()) {
            ItemStack rest = filled.copy();
            insertItem(rest, INVENTORY_START, INVENTORY_END, true);
            if (!rest.isEmpty()) {
                merchantInventory.setStack(0, rest);
                return;
            }
            merchantInventory.setStack(0, ItemStack.EMPTY);
        }
        for (int i = INVENTORY_START; i < INVENTORY_END; i++) {
            Slot slot = slots.get(i);
            if (PhonePay.isPhone(slot.getStack())) {
                ItemStack phone = slot.getStack();
                slot.setStack(ItemStack.EMPTY);
                merchantInventory.setStack(0, phone);
                return;
            }
        }
    }
}
