package io.github.efkrdnz.blockphone.mixin.client;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import io.github.efkrdnz.blockphone.client.api.PhoneLens;
import io.github.efkrdnz.blockphone.client.api.RemoteLens;
import io.github.efkrdnz.blockphone.client.camera.SelfieCamera;
import io.github.efkrdnz.blockphone.client.handheld.HandheldPhone;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.util.math.MatrixStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
    private void blockphone$selfieLens(Camera camera, float tickDelta, boolean changingFov, CallbackInfoReturnable<Double> cir) {
        if (changingFov && (PhoneLens.isRenderingSelfie() || RemoteLens.isRendering())) {
            // The front camera has its own wide lens, whatever the player's FOV setting.
            cir.setReturnValue(SelfieCamera.FOV);
        }
    }

    /** Before the world: the phone in hand's live screen, then the front camera's own view of the world. */
    @Inject(method = "renderWorld", at = @At("HEAD"))
    private void blockphone$beforeWorld(RenderTickCounter tickCounter, CallbackInfo ci) {
        if (!PhoneLens.isRenderingSelfie() && !RemoteLens.isRendering()) {
            RemoteLens.beforeWorld(tickCounter);
            HandheldPhone.paintLive();
            PhoneLens.beforeWorld(tickCounter);
        }
    }

    /** The world is drawn and the hand is not yet: what the back camera sees. */
    @Inject(method = "renderWorld", at = @At(value = "INVOKE_STRING",
            target = "Lnet/minecraft/util/profiler/Profiler;swap(Ljava/lang/String;)V", args = "ldc=hand"))
    private void blockphone$afterWorld(RenderTickCounter tickCounter, CallbackInfo ci) {
        if (!PhoneLens.isRenderingSelfie() && !RemoteLens.isRendering()) {
            PhoneLens.afterWorld();
        }
    }

    @WrapWithCondition(method = "renderHand", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/render/GameRenderer;bobView(Lnet/minecraft/client/util/math/MatrixStack;F)V"))
    private boolean blockphone$steadyPhoneHand(GameRenderer renderer, MatrixStack matrices, float tickDelta) {
        return !HandheldPhone.isHolding(MinecraftClient.getInstance().player);
    }

    /** No shake when hurt while the phone is up: its screen must stay where the phone screen is drawn. */
    @WrapWithCondition(method = "renderHand", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/render/GameRenderer;tiltViewWhenHurt(Lnet/minecraft/client/util/math/MatrixStack;F)V"))
    private boolean blockphone$steadyLiftedPhone(GameRenderer renderer, MatrixStack matrices, float tickDelta) {
        return !HandheldPhone.isLifting();
    }
}
