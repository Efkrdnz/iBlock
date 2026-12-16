package io.github.efkrdnz.blockphone.client.api;

import io.github.efkrdnz.blockphone.client.settings.PhoneSettings;
import io.github.efkrdnz.blockphone.sound.Ringtones;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.text.Text;
import org.jetbrains.annotations.Nullable;

/**
 * Rings the phone with the ringtone the player chose in Settings. For apps that take calls:
 * {@link #startRinging()} when one comes in, {@link #stopRinging()} when it is answered or gone.
 * Silent with Do Not Disturb on, or when the player chose Silent.
 */
public final class PhoneRingtones {
    @Nullable
    private static Ringtones.Ringtone playing;
    private static long tick;
    /** False for a preview, which plays the tune once. */
    private static boolean repeat;

    private PhoneRingtones() {
    }

    /** Called by BlockPhone every client tick. */
    public static void tick() {
        Ringtones.Ringtone ringtone = playing;
        if (ringtone == null) {
            return;
        }
        if (!repeat && tick >= ringtone.length()) {
            playing = null;
            return;
        }
        Ringtones.notesAt(ringtone, tick, note -> MinecraftClient.getInstance().getSoundManager().play(
                PositionedSoundInstance.master(note.sound().value(), note.pitch(), 1.0F)));
        tick++;
    }

    /** The id of the chosen ringtone ({@link Ringtones#SILENT} for none). */
    public static String selected() {
        String id = PhoneSettings.get().ringtone;
        return id == null || (!id.equals(Ringtones.SILENT) && Ringtones.get(id) == null) ? Ringtones.DEFAULT : id;
    }

    public static void select(String id) {
        PhoneSettings.get().ringtone = id;
        PhoneSettings.save();
    }

    /** Whether the phone rings out loud right now (not silent, not Do Not Disturb). */
    public static boolean loud() {
        return !PhoneSettings.get().doNotDisturb && Ringtones.get(selected()) != null;
    }

    public static void startRinging() {
        playing = loud() ? Ringtones.get(selected()) : null;
        repeat = true;
        tick = 0;
    }

    public static void stopRinging() {
        playing = null;
    }

    public static boolean ringing() {
        return playing != null && repeat;
    }

    /** Plays ringtone {@code id} once, as a taste. */
    public static void preview(String id) {
        playing = Ringtones.get(id);
        repeat = false;
        tick = 0;
    }

    public static Text name(String id) {
        return Text.translatable("ringtone.blockphone." + id);
    }
}
