package io.github.efkrdnz.blockbank.mixin;

import io.github.efkrdnz.blockbank.pay.PhonePay;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.slot.TradeOutputSlot;
import net.minecraft.village.Merchant;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tells {@link PhonePay} who is trading while the payment is taken. */
@Mixin(TradeOutputSlot.class)
public abstract class TradeOutputSlotMixin {
    @Shadow
    @Final
    private Merchant merchant;

    @Inject(method = "onTakeItem", at = @At("HEAD"))
    private void blockbank$enter(PlayerEntity player, ItemStack stack, CallbackInfo ci) {
        PhonePay.enter(player, merchant);
    }

    @Inject(method = "onTakeItem", at = @At("RETURN"))
    private void blockbank$exit(PlayerEntity player, ItemStack stack, CallbackInfo ci) {
        PhonePay.exit();
    }
}
