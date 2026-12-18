package io.github.efkrdnz.blocknpc.mixin.client;

import io.github.efkrdnz.blocknpc.client.NpcCamera;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.RenderTickCounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Where an NPC's photo of you is drawn: before the game's own view. */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Inject(method = "renderWorld", at = @At("HEAD"))
    private void blocknpc$photo(RenderTickCounter ticks, CallbackInfo ci) {
        NpcCamera.beforeWorld(ticks);
    }
}
