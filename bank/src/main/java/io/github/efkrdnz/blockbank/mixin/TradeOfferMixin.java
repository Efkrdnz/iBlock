package io.github.efkrdnz.blockbank.mixin;

import io.github.efkrdnz.blockbank.pay.PhonePay;
import net.minecraft.item.ItemStack;
import net.minecraft.village.TradeOffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Lets a phone in a trade slot stand for the emeralds, paid from the trader's bank account. */
@Mixin(TradeOffer.class)
public abstract class TradeOfferMixin {
    @Shadow
    public abstract ItemStack getDisplayedFirstBuyItem();

    @Shadow
    public abstract ItemStack getDisplayedSecondBuyItem();

    @Inject(method = "matchesBuyItems", at = @At("HEAD"), cancellable = true)
    private void blockbank$matchWithPhone(ItemStack first, ItemStack second, CallbackInfoReturnable<Boolean> cir) {
        if (!PhonePay.applies(first, second)) {
            return;
        }
        long price = PhonePay.price((TradeOffer) (Object) this, first, second);
        cir.setReturnValue(price >= 0 && PhonePay.canAfford(price));
    }

    @Inject(method = "depleteBuyItems", at = @At("HEAD"), cancellable = true)
    private void blockbank$payWithPhone(ItemStack first, ItemStack second, CallbackInfoReturnable<Boolean> cir) {
        if (!PhonePay.applies(first, second)) {
            return;
        }
        long price = PhonePay.price((TradeOffer) (Object) this, first, second);
        // Charge first: if the account can't pay, nothing in the slots is used up.
        if (price < 0 || !PhonePay.canAfford(price) || !PhonePay.charge(price)) {
            cir.setReturnValue(false);
            return;
        }
        if (!PhonePay.isPhone(first)) {
            first.decrement(getDisplayedFirstBuyItem().getCount());
        }
        ItemStack secondWanted = getDisplayedSecondBuyItem();
        if (!PhonePay.isPhone(second) && !secondWanted.isEmpty()) {
            second.decrement(secondWanted.getCount());
        }
        cir.setReturnValue(true);
    }
}
