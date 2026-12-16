package io.github.efkrdnz.blockphone.mixin.client;

import io.github.efkrdnz.blockphone.client.handheld.HandheldPhone;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A phone screen opened from the game waits for the phone in hand to come up to the face. */
@Mixin(MinecraftClient.class)
public abstract class PhoneLiftMixin {
    @Inject(method = "setScreen", at = @At("HEAD"), cancellable = true)
    private void blockphone$liftFirst(Screen screen, CallbackInfo ci) {
        if (HandheldPhone.holdBackScreen(screen)) {
            ci.cancel();
        }
    }
}
