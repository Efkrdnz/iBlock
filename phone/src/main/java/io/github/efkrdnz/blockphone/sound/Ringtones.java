package io.github.efkrdnz.blockphone.sound;

import java.util.List;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;

/**
 * The phone's ringtones: short tunes on note block sounds, repeated while the phone rings.
 * Shared by both sides, so the server can let the players around a ringing phone hear it too.
 */
public final class Ringtones {
    public static final String SILENT = "silent";
    public static final String DEFAULT = "classic";

    /** One note: {@code key} is a note block's 0 to 24, played {@code tick}s into the tune. */
    public record Note(int tick, RegistryEntry<SoundEvent> sound, int key) {
        public float pitch() {
            return (float) Math.pow(2, (key - 12) / 12.0);
        }
    }

    /** A tune, played again every {@code length} ticks. */
    public record Ringtone(String id, int length, List<Note> notes) {
    }

    public static final List<Ringtone> ALL = List.of(
            tune("classic", 60, SoundEvents.BLOCK_NOTE_BLOCK_BELL, 2,
                    19, 15, 19, 15, 19, 15, 19, 15, -1, -1, 19, 15, 19, 15, 19, 15, 19, 15),
            tune("chime", 50, SoundEvents.BLOCK_NOTE_BLOCK_CHIME, 3, 12, 16, 19, 24, -1, 19, 24),
            tune("marimba", 44, SoundEvents.BLOCK_NOTE_BLOCK_XYLOPHONE, 3, 12, 19, 16, 19, 24, 19, 16, 19),
            tune("retro", 50, SoundEvents.BLOCK_NOTE_BLOCK_BIT, 2, 6, 10, 13, 18, -1, 6, 10, 13, 18, 22),
            tune("pling", 44, SoundEvents.BLOCK_NOTE_BLOCK_PLING, 4, 13, 20, 17, 20, 13),
            tune("harp", 50, SoundEvents.BLOCK_NOTE_BLOCK_HARP, 3, 24, 21, 17, 14, 12, -1, 17, 12));

    private Ringtones() {
    }

    /** A tune of evenly spaced notes, {@code gap} ticks apart; -1 is a rest. */
    private static Ringtone tune(String id, int length, RegistryEntry<SoundEvent> sound, int gap, int... keys) {
        java.util.ArrayList<Note> notes = new java.util.ArrayList<>();
        for (int i = 0; i < keys.length; i++) {
            if (keys[i] >= 0) {
                notes.add(new Note(i * gap, sound, keys[i]));
            }
        }
        return new Ringtone(id, length, List.copyOf(notes));
    }

    /** The ringtone called {@code id}, or null for silent or unknown ids. */
    public static Ringtone get(String id) {
        for (Ringtone ringtone : ALL) {
            if (ringtone.id().equals(id)) {
                return ringtone;
            }
        }
        return null;
    }

    /** Calls {@code play} for each note due {@code tick} ticks after the phone started ringing. */
    public static void notesAt(Ringtone ringtone, long tick, java.util.function.Consumer<Note> play) {
        int at = (int) (tick % ringtone.length());
        for (Note note : ringtone.notes()) {
            if (note.tick() == at) {
                play.accept(note);
            }
        }
    }
}
