package io.github.efkrdnz.blockphone.client.browser.cef;

import com.google.gson.JsonObject;
import io.github.efkrdnz.blockphone.BlockPhone;
import io.github.efkrdnz.blockphone.client.api.PhoneNotifications;
import io.github.efkrdnz.blockphone.client.gallery.GalleryScreen;
import io.github.efkrdnz.blockphone.client.photo.PhotoFilter;
import io.github.efkrdnz.blockphone.client.photo.PhotoStorage;
import io.github.efkrdnz.blockphone.client.video.FFmpeg;
import io.github.efkrdnz.blockphone.client.video.VideoStorage;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.text.Text;
import org.cef.CefClient;
import org.cef.browser.CefBrowser;
import org.cef.callback.CefBeforeDownloadCallback;
import org.cef.callback.CefDownloadItem;
import org.cef.callback.CefDownloadItemCallback;
import org.cef.handler.CefDownloadHandlerAdapter;
import org.jetbrains.annotations.Nullable;

/**
 * Downloads in the Browser go to the Gallery: pictures become photos (as PNG, whatever the site
 * sent: JPEG, PNG, GIF, WebP, AVIF...) and videos go to the Videos tab (as MP4, with a cover
 * picture). Both remember the site they came from. Other kinds of file are not downloaded.
 */
final class BrowserDownloads {
    enum Kind {
        PHOTO,
        VIDEO
    }

    private record Pending(Kind kind, String page) {
    }

    private static final Map<Integer, Pending> ACTIVE = new ConcurrentHashMap<>();
    /** Percent done of the downloads under way, for the bar over the page. */
    private static final Map<Integer, Integer> PROGRESS = new ConcurrentHashMap<>();
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "BlockPhone browser downloads");
        thread.setDaemon(true);
        return thread;
    });
    private static final Pattern DURATION = Pattern.compile("Duration: (\\d+):(\\d+):(\\d+(?:\\.\\d+)?)");

    private BrowserDownloads() {
    }

    static void register(CefClient handle) {
        handle.addDownloadHandler(new CefDownloadHandlerAdapter() {
            @Override
            public void onBeforeDownload(CefBrowser b, CefDownloadItem item, String suggestedName,
                                         CefBeforeDownloadCallback callback) {
                BrowserTab tab = PhoneBrowser.findAnyThread(b);
                if (tab == null) {
                    return; // Another mod's browser: left alone (not continuing cancels it).
                }
                Kind kind = kindOf(item.getMimeType(), suggestedName, item.getURL());
                if (kind == null) {
                    BlockPhone.LOGGER.info("Not saving {} ({}) from the browser: not a picture or video", suggestedName, item.getMimeType());
                    tell(Text.translatable("browser.blockphone.save.unsupported"), null);
                    return;
                }
                try {
                    Path dir = partDir();
                    Files.createDirectories(dir);
                    Path part = dir.resolve(item.getId() + "-" + safeName(suggestedName));
                    ACTIVE.put(item.getId(), new Pending(kind, tab.url == null ? "" : tab.url));
                    PROGRESS.put(item.getId(), 0);
                    callback.Continue(part.toString(), false);
                    tell(Text.translatable(kind == Kind.PHOTO ? "browser.blockphone.save.saving_photo"
                            : "browser.blockphone.save.saving_video"), null);
                } catch (IOException e) {
                    BlockPhone.LOGGER.warn("Could not start a download", e);
                    tell(Text.translatable("browser.blockphone.save.failed"), null);
                }
            }

            @Override
            public void onDownloadUpdated(CefBrowser b, CefDownloadItem item, CefDownloadItemCallback callback) {
                int id = item.getId();
                Pending pending = ACTIVE.get(id);
                if (pending == null) {
                    return;
                }
                if (item.isComplete()) {
                    ACTIVE.remove(id);
                    String full = item.getFullPath();
                    WORKER.execute(() -> {
                        try {
                            store(pending, Path.of(full));
                        } finally {
                            PROGRESS.remove(id);
                        }
                    });
                } else if (item.isCanceled() || !item.isValid()) {
                    ACTIVE.remove(id);
                    PROGRESS.remove(id);
                    tell(Text.translatable("browser.blockphone.save.failed"), null);
                } else {
                    PROGRESS.put(id, Math.max(0, item.getPercentComplete()));
                }
            }
        });
    }

    /**
     * Saves the picture or video at {@code url} to the Gallery, through Chromium so that the
     * site's cookies go with it. Render thread.
     */
    static void save(BrowserTab tab, String url) {
        if (tab.browser != null) {
            tab.browser.startDownload(url);
        }
    }

    /** -1 if nothing is downloading, otherwise the least done download's percent. */
    static int progress() {
        return PROGRESS.values().stream().mapToInt(Integer::intValue).min().orElse(-1);
    }

    @Nullable
    static Kind kindOf(@Nullable String mime, @Nullable String name, @Nullable String url) {
        String type = mime == null ? "" : mime.toLowerCase(Locale.ROOT);
        if (type.startsWith("image/") && !type.contains("svg")) {
            return Kind.PHOTO;
        }
        if (type.startsWith("video/")) {
            return Kind.VIDEO;
        }
        for (String candidate : new String[] {name, url}) {
            if (candidate == null) {
                continue;
            }
            String lower = candidate.toLowerCase(Locale.ROOT);
            int query = lower.indexOf('?');
            if (query >= 0) {
                lower = lower.substring(0, query);
            }
            if (lower.matches(".*\\.(png|jpe?g|gif|webp|avif|bmp|jfif|heic)$")) {
                return Kind.PHOTO;
            }
            if (lower.matches(".*\\.(mp4|m4v|webm|mov|mkv)$")) {
                return Kind.VIDEO;
            }
        }
        return null;
    }

    private static Path partDir() {
        return MinecraftClient.getInstance().runDirectory.toPath().resolve("blockphone").resolve("downloads");
    }

    private static String safeName(@Nullable String name) {
        String clean = name == null ? "" : name.replaceAll("[^A-Za-z0-9._-]", "_");
        if (clean.length() > 60) {
            clean = clean.substring(clean.length() - 60);
        }
        return clean.isEmpty() ? "download" : clean;
    }

    private static void store(Pending pending, Path file) {
        try {
            JsonObject meta = new JsonObject();
            meta.addProperty("taken", OffsetDateTime.now().toString());
            if (!pending.page().isEmpty()) {
                meta.addProperty("source", pending.page());
            }
            if (pending.kind() == Kind.PHOTO) {
                Path saved = PhotoStorage.save(readPicture(file), PhotoFilter.NONE, meta).join();
                BlockPhone.LOGGER.info("Saved a picture from the browser to {}", saved);
                tell(Text.translatable("browser.blockphone.save.saved_photo"), GalleryScreen.Tab.PHOTOS);
            } else {
                Path saved = storeVideo(file, meta);
                BlockPhone.LOGGER.info("Saved a video from the browser to {}", saved);
                tell(Text.translatable("browser.blockphone.save.saved_video"), GalleryScreen.Tab.VIDEOS);
            }
        } catch (Exception e) {
            BlockPhone.LOGGER.warn("Could not save {} from the browser", file.getFileName(), e);
            tell(Text.translatable("browser.blockphone.save.failed"), null);
        } finally {
            try {
                Files.deleteIfExists(file);
            } catch (IOException ignored) {
                // Left in blockphone/downloads; harmless.
            }
        }
    }

    /** Any picture as an image: Java reads the common kinds; FFmpeg the rest (WebP, AVIF...). */
    private static NativeImage readPicture(Path file) throws IOException, InterruptedException {
        byte[] png = null;
        try {
            BufferedImage image = ImageIO.read(file.toFile());
            if (image != null) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                if (ImageIO.write(image, "png", out)) {
                    png = out.toByteArray();
                }
            }
        } catch (Exception e) {
            BlockPhone.LOGGER.debug("Java could not read {}, trying FFmpeg", file.getFileName(), e);
        }
        if (png == null) {
            Path converted = file.resolveSibling(file.getFileName() + ".png");
            try {
                ffmpeg(List.of("-y", "-i", file.toString(), "-frames:v", "1", "-update", "1", converted.toString()));
                png = Files.readAllBytes(converted);
            } finally {
                Files.deleteIfExists(converted);
            }
        }
        try (InputStream in = new ByteArrayInputStream(png)) {
            return NativeImage.read(NativeImage.Format.RGBA, in);
        }
    }

    private static Path storeVideo(Path file, JsonObject meta) throws IOException, InterruptedException {
        Path out = VideoStorage.newVideoFile();
        boolean mp4 = file.getFileName().toString().toLowerCase(Locale.ROOT).matches(".*\\.(mp4|m4v)$");
        try {
            if (mp4) {
                Files.copy(file, out, StandardCopyOption.REPLACE_EXISTING);
            } else {
                // WebM, MOV...: made into an MP4 the gallery and every site can take.
                ffmpeg(List.of("-y", "-i", file.toString(), "-c:v", FFmpeg.encoder(), "-pix_fmt", "yuv420p",
                        "-c:a", "aac", "-b:a", "160k", "-movflags", "+faststart", out.toString()));
            }
            String info = ffmpeg(List.of("-i", out.toString()), true);
            double seconds = 0;
            Matcher m = DURATION.matcher(info);
            if (m.find()) {
                seconds = Integer.parseInt(m.group(1)) * 3600 + Integer.parseInt(m.group(2)) * 60 + Double.parseDouble(m.group(3));
            }
            Path poster = VideoStorage.posterFor(out);
            String at = String.format(Locale.ROOT, "%.2f", Math.min(1.0, seconds / 3));
            ffmpeg(List.of("-y", "-ss", at, "-i", out.toString(), "-frames:v", "1", "-update", "1", poster.toString()), true);
            if (!Files.isRegularFile(poster)) {
                ffmpeg(List.of("-y", "-i", out.toString(), "-frames:v", "1", "-update", "1", poster.toString()));
            }
            JsonObject video = new JsonObject();
            video.addProperty("duration", Math.round(seconds * 100) / 100.0);
            video.addProperty("sound", info.contains("Audio:"));
            meta.add("video", video);
            VideoStorage.writeMetadata(poster, meta);
            return out;
        } catch (IOException | InterruptedException | RuntimeException e) {
            Files.deleteIfExists(out);
            Files.deleteIfExists(VideoStorage.posterFor(out));
            throw e;
        }
    }

    private static String ffmpeg(List<String> args) throws IOException, InterruptedException {
        return ffmpeg(args, false);
    }

    /** Runs FFmpeg (found or fetched first), returning what it printed. */
    private static String ffmpeg(List<String> args, boolean failureIsFine) throws IOException, InterruptedException {
        if (FFmpeg.state() != FFmpeg.State.READY) {
            tell(Text.translatable("browser.blockphone.save.converter"), null);
        }
        Path program;
        try {
            program = FFmpeg.ensure().join();
        } catch (Exception e) {
            throw new IOException("FFmpeg is not available", e);
        }
        List<String> command = new ArrayList<>();
        command.add(program.toString());
        command.add("-hide_banner");
        command.addAll(args);
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        byte[] output = process.getInputStream().readAllBytes();
        if (!process.waitFor(10, TimeUnit.MINUTES)) {
            process.destroyForcibly();
            throw new IOException("FFmpeg took too long");
        }
        String printed = new String(output, StandardCharsets.UTF_8);
        if (process.exitValue() != 0 && !failureIsFine) {
            String[] lines = printed.strip().split("\n");
            throw new IOException("FFmpeg failed: " + lines[lines.length - 1]);
        }
        return printed;
    }

    /** Shows a message over the page, or as a phone notification if the Browser is put away. */
    private static void tell(Text message, @Nullable GalleryScreen.Tab open) {
        MinecraftClient client = MinecraftClient.getInstance();
        client.execute(() -> {
            if (!BrowserScreen.notice(message, open)) {
                PhoneNotifications.post(BlockPhone.id("browser"), Text.translatable("app.blockphone.browser"), message);
            }
        });
    }
}
