package io.github.efkrdnz.blocktech.mixin.client;

import io.github.efkrdnz.blocktech.client.CameraFeed;
import io.github.efkrdnz.blocktech.client.MineProRecorder;
import net.minecraft.client.render.RenderTickCounter;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Security cameras and MinePros have a fixed lens (70°) that the feed can zoom. Also where
 * MinePro footage is taken: after the world (feeds) or after the whole frame (yourself).
 */
@Mixin(GameRenderer.class)
public class GameRendererMixin {
    @Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
    private void blocktech$cameraLens(Camera camera, float tickDelta, boolean changingFov, CallbackInfoReturnable<Double> cir) {
        if (changingFov && CameraFeed.active()) {
            cir.setReturnValue(70.0 / CameraFeed.zoom());
        }
    }

    @Inject(method = "renderWorld", at = @At("HEAD"))
    private void blocktech$phoneFeed(RenderTickCounter ticks, CallbackInfo ci) {
        io.github.efkrdnz.blocktech.client.SecurityLens.beforeWorld(ticks);
    }

    @Inject(method = "renderWorld", at = @At("TAIL"))
    private void blocktech$filmFeed(RenderTickCounter tickCounter, CallbackInfo ci) {
        MineProRecorder.afterWorld();
    }

    @Inject(method = "render", at = @At("TAIL"))
    private void blocktech$filmScreen(RenderTickCounter tickCounter, boolean tick, CallbackInfo ci) {
        MineProRecorder.afterFrame();
    }
}
