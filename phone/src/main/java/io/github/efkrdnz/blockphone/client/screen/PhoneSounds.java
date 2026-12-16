package io.github.efkrdnz.blockphone.client.screen;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvents;

public final class PhoneSounds {
    private PhoneSounds() {
    }

    public static void click() {
        MinecraftClient.getInstance().getSoundManager()
                .play(PositionedSoundInstance.master(SoundEvents.UI_BUTTON_CLICK.value(), 1.6F, 0.4F));
    }
}
