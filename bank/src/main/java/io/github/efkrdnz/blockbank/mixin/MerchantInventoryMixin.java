package io.github.efkrdnz.blockbank.mixin;

import io.github.efkrdnz.blockbank.pay.PhonePay;
import net.minecraft.village.Merchant;
import net.minecraft.village.MerchantInventory;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tells {@link PhonePay} who is trading while the result slot is worked out. */
@Mixin(MerchantInventory.class)
public abstract class MerchantInventoryMixin {
    @Shadow
    @Final
    private Merchant merchant;

    @Inject(method = "updateOffers", at = @At("HEAD"))
    private void blockbank$enter(CallbackInfo ci) {
        PhonePay.enter(merchant.getCustomer(), merchant);
    }

    @Inject(method = "updateOffers", at = @At("RETURN"))
    private void blockbank$exit(CallbackInfo ci) {
        PhonePay.exit();
    }
}
