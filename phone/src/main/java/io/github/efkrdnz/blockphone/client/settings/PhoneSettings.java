package io.github.efkrdnz.blockphone.client.settings;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.annotations.SerializedName;
import io.github.efkrdnz.blockphone.BlockPhone;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;

/** The player's phone settings, kept on this computer in {@code config/blockphone.json}. */
public final class PhoneSettings {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    /** Artwork scale only. The Sky launcher's grid and touch targets do not move. */
    public enum IconSize {
        @SerializedName("small") SMALL,
        @SerializedName("normal") NORMAL,
        @SerializedName("large") LARGE;

        public int pixels(int normal, int limit) {
            return switch (this) {
                case SMALL -> Math.max(1, Math.round(normal * 0.78f));
                case NORMAL -> normal;
                case LARGE -> Math.min(normal + Math.max(2, normal / 6), limit);
            };
        }
    }

    /** What is saved. Fields are read by Gson, so keep their names stable. */
    public static final class Data {
        /** Missing values start in Sky OS. Keep saved preset IDs stable across display-name changes. */
        public String operatingSystem = "blockphone:sky";
        public IconSize skyIconSize = IconSize.NORMAL;
        /** Kept across OS switches. Existing profiles start with Sky's light palette. */
        public boolean skyDarkMode;

        /** Unknown enum values from a future config decode as null. */
        public IconSize iconSize() {
            return skyIconSize == null ? IconSize.NORMAL : skyIconSize;
        }

        /** See {@link io.github.efkrdnz.blockphone.client.wallpaper.Wallpaper}. */
        public String wallpaper = "";
        /** App ids on the home screen, in order; null until the player changes it. */
        public List<String> home;
        /** Every app id the phone has seen, so apps from newly installed mods can be added once. */
        public List<String> known = new ArrayList<>();
        /** App ids whose notifications are turned off. */
        public List<String> muted = new ArrayList<>();
        public boolean doNotDisturb;
        /** See {@link io.github.efkrdnz.blockphone.sound.Ringtones}. */
        public String ringtone = io.github.efkrdnz.blockphone.sound.Ringtones.DEFAULT;
    }

    private static Data data;

    private PhoneSettings() {
    }

    public static Data get() {
        if (data == null) {
            data = load();
        }
        return data;
    }

    public static IconSize iconSize() {
        return get().iconSize();
    }

    public static boolean darkMode() {
        return get().skyDarkMode;
    }

    public static void setDarkMode(boolean enabled) {
        if (enabled != darkMode()) {
            get().skyDarkMode = enabled;
            save();
        }
    }

    public static void setIconSize(IconSize size) {
        if (size != null && size != iconSize()) {
            get().skyIconSize = size;
            save();
        }
    }

    public static void save() {
        Path file = file();
        try {
            Files.createDirectories(file.getParent());
            try (Writer writer = Files.newBufferedWriter(file)) {
                GSON.toJson(get(), writer);
            }
        } catch (IOException e) {
            BlockPhone.LOGGER.warn("Could not save phone settings {}", file, e);
        }
    }

    private static Data load() {
        Path file = file();
        if (Files.exists(file)) {
            try (Reader reader = Files.newBufferedReader(file)) {
                Data read = GSON.fromJson(reader, Data.class);
                if (read != null) {
                    if (read.wallpaper == null) {
                        read.wallpaper = "";
                    }
                    if (read.known == null) {
                        read.known = new ArrayList<>();
                    }
                    if (read.muted == null) {
                        read.muted = new ArrayList<>();
                    }
                    return read;
                }
            } catch (IOException | RuntimeException e) {
                BlockPhone.LOGGER.warn("Could not read phone settings {}", file, e);
            }
        }
        return new Data();
    }

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("blockphone.json");
    }
}
