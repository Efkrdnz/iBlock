package io.github.efkrdnz.blockphone.mixin.client;

import com.llamalad7.mixinextras.injector.WrapWithCondition;
import io.github.efkrdnz.blockphone.client.handheld.HandheldPhone;
import io.github.efkrdnz.blockphone.client.handheld.HandheldPhoneRenderer;
import io.github.efkrdnz.blockphone.item.PhoneItems;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.item.HeldItemRenderer;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Hand;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * In first person, the phone is drawn as a 3D phone with its live screen, and it does not
 * lag behind when the player turns, so it stays steady.
 */
@Mixin(HeldItemRenderer.class)
public abstract class HeldItemRendererMixin {
    /** Keep the vanilla hand transform and use the physical phone for both presets. */
    @Inject(method = "renderItem(Lnet/minecraft/entity/LivingEntity;Lnet/minecraft/item/ItemStack;Lnet/minecraft/client/render/model/json/ModelTransformationMode;ZLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V",
            at = @At("HEAD"), cancellable = true)
    private void blockphone$thirdPerson(LivingEntity holder, ItemStack stack, ModelTransformationMode mode, boolean leftHand,
                                         MatrixStack matrices, VertexConsumerProvider consumers, int light, CallbackInfo ci) {
        if ((mode == ModelTransformationMode.THIRD_PERSON_LEFT_HAND || mode == ModelTransformationMode.THIRD_PERSON_RIGHT_HAND)
                && stack.isOf(PhoneItems.PHONE)) {
            HandheldPhoneRenderer.thirdPerson(holder, matrices, consumers, light);
            ci.cancel();
        }
    }

    @Inject(method = "renderFirstPersonItem", at = @At("HEAD"), cancellable = true)
    private void blockphone$renderPhone(AbstractClientPlayerEntity player, float tickDelta, float pitch, Hand hand,
                                        float swingProgress, ItemStack item, float equipProgress, MatrixStack matrices,
                                        VertexConsumerProvider vertexConsumers, int light, CallbackInfo ci) {
        if (item.isOf(PhoneItems.PHONE) && !player.isUsingSpyglass()) {
            HandheldPhoneRenderer.render(player, tickDelta, hand, swingProgress, equipProgress, matrices, vertexConsumers, light);
            ci.cancel();
        }
    }

    /** The two rotations in renderItem make held items trail the view when turning; skip them for the phone. */
    @WrapWithCondition(method = "renderItem(FLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider$Immediate;Lnet/minecraft/client/network/ClientPlayerEntity;I)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/util/math/MatrixStack;multiply(Lorg/joml/Quaternionf;)V"))
    private boolean blockphone$noPhoneSway(MatrixStack matrices, Quaternionf rotation, float tickDelta, MatrixStack m,
                                           VertexConsumerProvider.Immediate consumers, ClientPlayerEntity player, int light) {
        return !HandheldPhone.isHolding(player);
    }
}
