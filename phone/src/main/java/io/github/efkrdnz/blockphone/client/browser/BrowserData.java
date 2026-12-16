package io.github.efkrdnz.blockphone.client.browser;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import io.github.efkrdnz.blockphone.BlockPhone;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import net.minecraft.client.MinecraftClient;

/**
 * What the Browser remembers on this computer: bookmarks, recent pages and settings. Saved in
 * {@code blockphone/browser.json}, shared by every world.
 */
public final class BrowserData {
    public static final int MAX_HISTORY = 60;
    public static final int MAX_BOOKMARKS = 40;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final Pattern HOST = Pattern.compile("(?i)([a-z0-9-]+\\.)+[a-z]{2,}(:\\d+)?(/.*)?|localhost(:\\d+)?(/.*)?");

    public enum Engine {
        GOOGLE("Google", "https://www.google.com/search?q="),
        DUCKDUCKGO("DuckDuckGo", "https://duckduckgo.com/?q="),
        BING("Bing", "https://www.bing.com/search?q=");

        public final String label;
        public final String query;

        Engine(String label, String query) {
            this.label = label;
            this.query = query;
        }
    }

    public record Page(String url, String title, long time) {
    }

    /** The saved file's shape. */
    private static final class Stored {
        String engine = Engine.GOOGLE.name();
        boolean mobile = true;
        boolean sharp = true;
        List<Page> bookmarks = new ArrayList<>();
        List<Page> history = new ArrayList<>();
    }

    private static Stored data;

    private BrowserData() {
    }

    private static Stored data() {
        if (data == null) {
            data = new Stored();
            Path file = file();
            if (Files.exists(file)) {
                try (Reader reader = Files.newBufferedReader(file)) {
                    Stored read = GSON.fromJson(reader, Stored.class);
                    if (read != null) {
                        data = read;
                        if (data.bookmarks == null) data.bookmarks = new ArrayList<>();
                        if (data.history == null) data.history = new ArrayList<>();
                    }
                } catch (Exception e) {
                    BlockPhone.LOGGER.warn("Could not read {}", file, e);
                }
            }
        }
        return data;
    }

    public static void save() {
        Path file = file();
        try {
            Files.createDirectories(file.getParent());
            try (Writer writer = Files.newBufferedWriter(file)) {
                GSON.toJson(data(), writer);
            }
        } catch (IOException e) {
            BlockPhone.LOGGER.warn("Could not save {}", file, e);
        }
    }

    private static Path file() {
        return MinecraftClient.getInstance().runDirectory.toPath().resolve("blockphone").resolve("browser.json");
    }

    // ---- settings ----

    public static Engine engine() {
        try {
            return Engine.valueOf(data().engine);
        } catch (IllegalArgumentException | NullPointerException e) {
            return Engine.GOOGLE;
        }
    }

    public static void setEngine(Engine engine) {
        data().engine = engine.name();
        save();
    }

    /** Whether sites are asked for their phone version. */
    public static boolean mobile() {
        return data().mobile;
    }

    public static void setMobile(boolean mobile) {
        data().mobile = mobile;
        save();
    }

    /**
     * Whether pages are drawn at a higher resolution than the screen and scaled down, so
     * they look sharp and video sites send their better quality.
     */
    public static boolean sharp() {
        return data().sharp;
    }

    public static void setSharp(boolean sharp) {
        data().sharp = sharp;
        save();
    }

    // ---- addresses ----

    /** Turns what was typed in the address bar into a page to open: an address, or a search. */
    public static String toUrl(String typed) {
        String text = typed.strip();
        if (text.isEmpty()) {
            return "";
        }
        String lower = text.toLowerCase(Locale.ROOT);
        if (lower.matches("[a-z][a-z0-9+.-]*://.*") || lower.startsWith("about:") || lower.startsWith("data:")) {
            return text;
        }
        if (!text.contains(" ") && HOST.matcher(text).matches()) {
            return (lower.startsWith("localhost") ? "http://" : "https://") + text;
        }
        return engine().query + URLEncoder.encode(text, StandardCharsets.UTF_8);
    }

    /** If the address is a search on one of the engines, the words searched for; else null. */
    public static String searchText(String url) {
        for (Engine engine : Engine.values()) {
            String base = engine.query.substring(0, engine.query.indexOf('?'));
            if (url.startsWith(base + "?") || url.startsWith(base + "/?")) {
                for (String part : url.substring(url.indexOf('?') + 1).split("&")) {
                    if (part.startsWith("q=")) {
                        try {
                            return java.net.URLDecoder.decode(part.substring(2), StandardCharsets.UTF_8);
                        } catch (IllegalArgumentException e) {
                            return null;
                        }
                    }
                }
            }
        }
        return null;
    }

    /** A short form of an address for lists: no scheme, no "www.", no trailing slash. */
    public static String shortUrl(String url) {
        String s = url.replaceFirst("^[a-zA-Z]+://", "").replaceFirst("^www\\.", "");
        return s.endsWith("/") ? s.substring(0, s.length() - 1) : s;
    }

    // ---- bookmarks ----

    public static List<Page> bookmarks() {
        return List.copyOf(data().bookmarks);
    }

    public static boolean isBookmarked(String url) {
        return data().bookmarks.stream().anyMatch(p -> p.url().equals(url));
    }

    /** Adds or removes a bookmark; returns whether the page is now bookmarked. */
    public static boolean toggleBookmark(String url, String title) {
        List<Page> list = data().bookmarks;
        if (list.removeIf(p -> p.url().equals(url))) {
            save();
            return false;
        }
        if (list.size() >= MAX_BOOKMARKS) {
            list.remove(list.size() - 1);
        }
        list.add(0, new Page(url, title, System.currentTimeMillis()));
        save();
        return true;
    }

    public static void removeBookmark(String url) {
        if (data().bookmarks.removeIf(p -> p.url().equals(url))) {
            save();
        }
    }

    // ---- history ----

    public static List<Page> history() {
        return List.copyOf(data().history);
    }

    /** Records a visit, newest first; a page visited again moves to the top. */
    public static void visited(String url, String title) {
        if (url.isEmpty() || url.startsWith("about:") || url.startsWith("data:")) {
            return;
        }
        List<Page> list = data().history;
        list.removeIf(p -> p.url().equals(url));
        list.add(0, new Page(url, title, System.currentTimeMillis()));
        while (list.size() > MAX_HISTORY) {
            list.remove(list.size() - 1);
        }
        save();
    }

    /** A page's title arrived after it was recorded. */
    public static void titled(String url, String title) {
        List<Page> list = data().history;
        for (int i = 0; i < list.size(); i++) {
            Page page = list.get(i);
            if (page.url().equals(url) && !page.title().equals(title)) {
                list.set(i, new Page(url, title, page.time()));
                save();
                return;
            }
        }
    }

    public static void clearHistory() {
        data().history.clear();
        save();
    }
}
