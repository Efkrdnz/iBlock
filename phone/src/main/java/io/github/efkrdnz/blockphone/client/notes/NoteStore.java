package io.github.efkrdnz.blockphone.client.notes;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import io.github.efkrdnz.blockphone.BlockPhone;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.client.MinecraftClient;

/**
 * The player's notes, on this computer in {@code .minecraft/blockphone/notes.json}, so they
 * are the same in every world and server, like notes on a real phone.
 */
public final class NoteStore {
    /** Longest note, so it still fits in one export message (and 100 book pages). */
    public static final int MAX_LENGTH = 8000;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private static List<Note> notes;

    private NoteStore() {
    }

    /** Pinned notes first, then the most recently edited. */
    public static List<Note> sorted() {
        List<Note> list = new ArrayList<>(all());
        list.sort(Comparator.comparing((Note n) -> !n.pinned).thenComparing(n -> -n.edited));
        return list;
    }

    /** Notes whose text contains {@code query} (any case), sorted. */
    public static List<Note> search(String query) {
        String q = query.strip().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) {
            return sorted();
        }
        return sorted().stream().filter(n -> n.text.toLowerCase(Locale.ROOT).contains(q)).toList();
    }

    public static Note create() {
        Note note = new Note();
        note.id = UUID.randomUUID().toString();
        note.created = note.edited = System.currentTimeMillis();
        all().add(note);
        return note;
    }

    public static void delete(Note note) {
        all().remove(note);
        save();
    }

    /** Drops notes left empty, e.g. a new note closed without typing. */
    public static void removeIfEmpty(Note note) {
        if (note.text.isBlank()) {
            all().remove(note);
            save();
        }
    }

    private static List<Note> all() {
        if (notes == null) {
            notes = load();
        }
        return notes;
    }

    public static void save() {
        Path file = file();
        try {
            Files.createDirectories(file.getParent());
            Path temp = file.resolveSibling("notes.json.tmp");
            try (Writer writer = Files.newBufferedWriter(temp)) {
                GSON.toJson(all().stream().filter(n -> !n.text.isBlank()).toList(), writer);
            }
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            BlockPhone.LOGGER.warn("Could not save notes {}", file, e);
        }
    }

    private static List<Note> load() {
        Path file = file();
        List<Note> list = new ArrayList<>();
        if (Files.exists(file)) {
            try (Reader reader = Files.newBufferedReader(file)) {
                List<Note> read = GSON.fromJson(reader, new TypeToken<List<Note>>() { }.getType());
                if (read != null) {
                    for (Note note : read) {
                        if (note != null && note.text != null) {
                            if (note.id == null) {
                                note.id = UUID.randomUUID().toString();
                            }
                            list.add(note);
                        }
                    }
                }
            } catch (IOException | RuntimeException e) {
                BlockPhone.LOGGER.warn("Could not read notes {}", file, e);
            }
        }
        return list;
    }

    private static Path file() {
        return MinecraftClient.getInstance().runDirectory.toPath().resolve("blockphone").resolve("notes.json");
    }
}
