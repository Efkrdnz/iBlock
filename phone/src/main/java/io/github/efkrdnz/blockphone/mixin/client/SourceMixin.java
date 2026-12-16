package io.github.efkrdnz.blockphone.mixin.client;

import io.github.efkrdnz.blockphone.client.video.GameAudioRecorder;
import net.minecraft.client.sound.AudioStream;
import net.minecraft.client.sound.Source;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Notes when each streamed sound (music, records) starts, so a video that begins in the
 * middle of a song records it from the right place.
 */
@Mixin(Source.class)
public abstract class SourceMixin implements GameAudioRecorder.SourcePointer {
    @Shadow
    @Final
    private int pointer;

    @Inject(method = "setStream", at = @At("HEAD"))
    private void blockphone$streamStarted(AudioStream stream, CallbackInfo ci) {
        GameAudioRecorder.streamStarted(pointer);
    }

    @Override
    public int blockphone$pointer() {
        return pointer;
    }
}
