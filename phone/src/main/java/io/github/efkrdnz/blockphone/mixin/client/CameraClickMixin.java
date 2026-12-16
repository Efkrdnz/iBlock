package io.github.efkrdnz.blockphone.mixin.client;

import io.github.efkrdnz.blockphone.client.camera.CameraMode;
import io.github.efkrdnz.blockphone.client.handheld.HandCursor;
import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** With the camera up on the phone in hand, left-click is the shutter: no hitting or breaking. */
@Mixin(MinecraftClient.class)
public abstract class CameraClickMixin {
    @Inject(method = "onWindowFocusChanged", at = @At("HEAD"))
    private void blockphone$releaseOnBlur(boolean focused, CallbackInfo ci) {
        if (!focused) HandCursor.cancel();
    }

    @Inject(method = "doItemUse", at = @At("HEAD"), cancellable = true)
    private void blockphone$preventItemUse(CallbackInfo ci) {
        if (HandCursor.active()) ci.cancel();
    }

    @Inject(method = "doAttack", at = @At("HEAD"), cancellable = true)
    private void blockphone$shutter(CallbackInfoReturnable<Boolean> cir) {
        if (HandCursor.active() || CameraMode.leftClickInHand((MinecraftClient) (Object) this)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "handleBlockBreaking", at = @At("HEAD"), cancellable = true)
    private void blockphone$noBreaking(boolean breaking, CallbackInfo ci) {
        if (breaking && (HandCursor.active() || CameraMode.leftClickIsShutter((MinecraftClient) (Object) this))) {
            ci.cancel();
        }
    }
}
