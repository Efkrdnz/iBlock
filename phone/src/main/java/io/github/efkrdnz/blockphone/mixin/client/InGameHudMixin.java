package io.github.efkrdnz.blockphone.mixin.client;

import io.github.efkrdnz.blockphone.client.handheld.HandheldPhone;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.client.render.RenderTickCounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** No hotbar or crosshair over the phone while it is up at the face. */
@Mixin(InGameHud.class)
public abstract class InGameHudMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void blockphone$hideForPhone(DrawContext context, RenderTickCounter tickCounter, CallbackInfo ci) {
        if (HandheldPhone.isLifting()) {
            ci.cancel();
        }
    }
}
