package io.github.efkrdnz.maidlink.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;

/** The app's sounds, played to the player only. */
public final class MaidSounds {
    private MaidSounds() {
    }

    /** A message from her arrived. */
    static void message() {
        play(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 1.6f, 0.5f);
    }

    /** One ring of an outgoing call. */
    static void ring() {
        play(SoundEvents.BLOCK_NOTE_BLOCK_PLING.value(), 1.2f, 0.45f);
        play(SoundEvents.BLOCK_NOTE_BLOCK_PLING.value(), 1.5f, 0.35f);
    }

    static void pickUp() {
        play(SoundEvents.BLOCK_NOTE_BLOCK_BELL.value(), 1.8f, 0.5f);
    }

    static void hangUp() {
        play(SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), 0.8f, 0.6f);
    }

    public static void sent() {
        play(SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), 1.6f, 0.3f);
    }

    private static void play(SoundEvent sound, float pitch, float volume) {
        MinecraftClient.getInstance().getSoundManager().play(PositionedSoundInstance.master(sound, pitch, volume));
    }
}
