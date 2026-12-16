package io.github.efkrdnz.blockphone.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import io.github.efkrdnz.blockphone.client.camera.SelfieCamera;
import net.minecraft.client.render.entity.feature.HeldItemFeatureRenderer;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Draws nothing in the hand holding the phone in a selfie: the phone is the camera. The other hand shows. */
@Mixin(HeldItemFeatureRenderer.class)
public abstract class HeldItemFeatureRendererMixin {
    @ModifyExpressionValue(method = "render", at = {
            @At(value = "INVOKE", target = "Lnet/minecraft/entity/LivingEntity;getMainHandStack()Lnet/minecraft/item/ItemStack;"),
            @At(value = "INVOKE", target = "Lnet/minecraft/entity/LivingEntity;getOffHandStack()Lnet/minecraft/item/ItemStack;")})
    private ItemStack blockphone$selfieHand(ItemStack original, @com.llamalad7.mixinextras.sugar.Local(argsOnly = true) LivingEntity entity) {
        return SelfieCamera.isSelfieTaker(entity) ? SelfieCamera.heldStack(original) : original;
    }
}
