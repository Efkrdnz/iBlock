package io.github.efkrdnz.blockphone.client.video;

import io.github.efkrdnz.blockphone.BlockPhone;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import net.minecraft.client.MinecraftClient;
import org.jetbrains.annotations.Nullable;

/**
 * Finds the FFmpeg program that turns recorded frames into MP4 videos, downloading it on
 * first use the way MCEF downloads Chromium.
 *
 * <p>In order it tries: the {@code -Dblockphone.ffmpeg=<path>} system property, a copy
 * downloaded earlier into {@code .minecraft/blockphone/ffmpeg/}, and {@code ffmpeg} on
 * the PATH. Failing those it downloads the build JavaCPP publishes on Maven Central for
 * this computer (Windows, macOS or Linux, x64 or ARM), checks it against a hash written
 * here, and unpacks the program and its libraries.
 */
public final class FFmpeg {
    private static final String VERSION = "8.1.2-1.5.14";
    private static final List<String> MIRRORS = List.of(
            "https://repo1.maven.org/maven2",
            "https://maven-central.storage-download.googleapis.com/maven2");
    /** Video encoders to use, best first. Every build has mpeg4, the last resort. */
    private static final List<String> ENCODERS = List.of(
            "libx264", "libopenh264", "h264_mf", "h264_videotoolbox", "mpeg4");

    public enum State { UNKNOWN, CHECKING, DOWNLOADING, READY, FAILED }

    private record Platform(String classifier, String sha1, String program) {
    }

    private static volatile State state = State.UNKNOWN;
    private static volatile float progress;
    @Nullable
    private static volatile String problem;
    @Nullable
    private static volatile Path program;
    private static volatile String encoder = "mpeg4";
    @Nullable
    private static CompletableFuture<Path> pending;

    private FFmpeg() {
    }

    public static State state() {
        return state;
    }

    /** Download progress, 0 to 1. */
    public static float progress() {
        return progress;
    }

    @Nullable
    public static String problem() {
        return problem;
    }

    /** The program, once {@link #ensure} has found it. */
    @Nullable
    public static Path program() {
        return program;
    }

    /** The best H.264 encoder the program has (or mpeg4). */
    public static String encoder() {
        return encoder;
    }

    /** Finds or downloads FFmpeg, once. Later calls share the first's result. */
    public static synchronized CompletableFuture<Path> ensure() {
        if (pending != null && !(state == State.FAILED)) {
            return pending;
        }
        state = State.CHECKING;
        problem = null;
        pending = CompletableFuture.supplyAsync(() -> {
            try {
                Path found = locate();
                encoder = pickEncoder(found);
                program = found;
                state = State.READY;
                BlockPhone.LOGGER.info("Recording videos with {} ({})", found, encoder);
                return found;
            } catch (Exception e) {
                BlockPhone.LOGGER.error("FFmpeg is not available", e);
                problem = e.getMessage() == null ? e.toString() : e.getMessage();
                state = State.FAILED;
                throw new RuntimeException(e);
            }
        }, runnable -> {
            Thread thread = new Thread(runnable, "BlockPhone FFmpeg setup");
            thread.setDaemon(true);
            thread.start();
        });
        return pending;
    }

    private static Path locate() throws IOException, InterruptedException {
        String property = System.getProperty("blockphone.ffmpeg");
        if (property != null && !property.isBlank()) {
            Path path = Path.of(property);
            if (works(path.toString())) {
                return path;
            }
            throw new IOException("-Dblockphone.ffmpeg points to " + property + ", which does not run");
        }
        Platform platform = platform();
        Path dir = MinecraftClient.getInstance().runDirectory.toPath().resolve("blockphone").resolve("ffmpeg");
        if (platform != null) {
            Path downloaded = dir.resolve(platform.classifier()).resolve(platform.program());
            if (Files.isRegularFile(downloaded) && works(downloaded.toString())) {
                return downloaded;
            }
        }
        String onPath = platform != null && platform.program().endsWith(".exe") ? "ffmpeg.exe" : "ffmpeg";
        if (!Boolean.getBoolean("blockphone.ffmpeg.noSystem") && works(onPath)) {
            return Path.of(onPath);
        }
        if (platform == null) {
            throw new IOException("No FFmpeg download for " + System.getProperty("os.name") + " " + System.getProperty("os.arch")
                    + ". Install FFmpeg and put it on the PATH.");
        }
        return download(platform, dir.resolve(platform.classifier()));
    }

    @Nullable
    private static Platform platform() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
        boolean arm = arch.contains("aarch64") || arch.contains("arm64");
        boolean x64 = arch.contains("amd64") || arch.contains("x86_64");
        if (os.contains("win") && x64) {
            return new Platform("windows-x86_64-gpl", "774c7322051968d17fbcba085b04a99145926730", "ffmpeg.exe");
        }
        if (os.contains("mac") || os.contains("darwin")) {
            return arm ? new Platform("macosx-arm64-gpl", "2f7f1c788250cf7a0882a58ab2b2563398c2a8b1", "ffmpeg")
                    : x64 ? new Platform("macosx-x86_64-gpl", "7622da42df00889cd16a3ecdd8bfcca8c7e21442", "ffmpeg") : null;
        }
        if (os.contains("linux")) {
            return arm ? new Platform("linux-arm64-gpl", "e5644cca6a70471c720c7d4b217bed89e530f430", "ffmpeg")
                    : x64 ? new Platform("linux-x86_64-gpl", "9229d2a97e7fbab652c3d657eb97d3b31b72fa7d", "ffmpeg") : null;
        }
        return null;
    }

    private static Path download(Platform platform, Path target) throws IOException, InterruptedException {
        state = State.DOWNLOADING;
        progress = 0;
        Files.createDirectories(target.getParent());
        Path jar = target.getParent().resolve(platform.classifier() + ".jar.part");
        String file = "/org/bytedeco/ffmpeg/" + VERSION + "/ffmpeg-" + VERSION + "-" + platform.classifier() + ".jar";
        HttpClient http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(20))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        IOException last = null;
        for (String mirror : MIRRORS) {
            try {
                fetch(http, mirror + file, jar, platform.sha1());
                last = null;
                break;
            } catch (IOException e) {
                BlockPhone.LOGGER.warn("Could not download FFmpeg from {}: {}", mirror, e.getMessage());
                last = e;
            }
        }
        if (last != null) {
            Files.deleteIfExists(jar);
            throw new IOException("Could not download FFmpeg: " + last.getMessage(), last);
        }

        // Unpack the program and the libraries it loads from its own folder; the
        // Java bindings (jni*) are not needed.
        Path temp = target.resolveSibling(platform.classifier() + ".unpacking");
        deleteTree(temp);
        Files.createDirectories(temp);
        String prefix = "org/bytedeco/ffmpeg/" + platform.classifier() + "/";
        try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(jar))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                String name = entry.getName();
                if (entry.isDirectory() || !name.startsWith(prefix)) {
                    continue;
                }
                String base = name.substring(prefix.length());
                if (base.contains("/") || base.contains("\\") || base.startsWith("jni") || base.startsWith("libjni")
                        || base.startsWith("ffprobe")) {
                    continue;
                }
                Files.copy(zip, temp.resolve(base), StandardCopyOption.REPLACE_EXISTING);
            }
        }
        Path exe = temp.resolve(platform.program());
        if (!Files.isRegularFile(exe)) {
            throw new IOException("The FFmpeg download has no " + platform.program());
        }
        exe.toFile().setExecutable(true);
        deleteTree(target);
        Files.move(temp, target);
        Files.deleteIfExists(jar);
        Path installed = target.resolve(platform.program());
        if (!works(installed.toString())) {
            throw new IOException("The downloaded FFmpeg does not run on this computer");
        }
        return installed;
    }

    private static void fetch(HttpClient http, String url, Path out, String sha1) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofMinutes(10)).GET().build();
        HttpResponse<InputStream> response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
        if (response.statusCode() != 200) {
            response.body().close();
            throw new IOException("HTTP " + response.statusCode());
        }
        long total = response.headers().firstValueAsLong("content-length").orElse(-1);
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-1");
        } catch (Exception e) {
            throw new IOException(e);
        }
        try (InputStream in = response.body(); var file = Files.newOutputStream(out)) {
            byte[] buffer = new byte[64 * 1024];
            long done = 0;
            int n;
            while ((n = in.read(buffer)) > 0) {
                file.write(buffer, 0, n);
                digest.update(buffer, 0, n);
                done += n;
                if (total > 0) {
                    progress = done / (float) total;
                }
            }
        }
        String got = HexFormat.of().formatHex(digest.digest());
        if (!got.equalsIgnoreCase(sha1)) {
            Files.deleteIfExists(out);
            throw new IOException("the download did not match its checksum");
        }
    }

    private static boolean works(String exe) {
        try {
            Process process = new ProcessBuilder(exe, "-hide_banner", "-version").redirectErrorStream(true).start();
            process.getInputStream().readAllBytes();
            return process.waitFor(20, TimeUnit.SECONDS) && process.exitValue() == 0;
        } catch (IOException e) {
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private static String pickEncoder(Path exe) throws IOException, InterruptedException {
        Process process = new ProcessBuilder(exe.toString(), "-hide_banner", "-encoders").redirectErrorStream(true).start();
        String list = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        process.waitFor(20, TimeUnit.SECONDS);
        List<String> names = new ArrayList<>();
        for (String line : list.split("\\R")) {
            String[] parts = line.trim().split("\\s+");
            if (parts.length >= 2 && parts[0].length() == 6) {
                names.add(parts[1]);
            }
        }
        for (String candidate : ENCODERS) {
            if (names.contains(candidate)) {
                return candidate;
            }
        }
        throw new IOException("This FFmpeg has no video encoder BlockPhone can use");
    }

    /** Encoder options for a good, quick-to-encode video. */
    static List<String> encoderArgs(String encoder) {
        return switch (encoder) {
            case "libx264" -> List.of("-c:v", "libx264", "-preset", "veryfast", "-crf", "21", "-pix_fmt", "yuv420p");
            case "mpeg4" -> List.of("-c:v", "mpeg4", "-q:v", "3", "-pix_fmt", "yuv420p");
            default -> List.of("-c:v", encoder, "-b:v", "8M", "-pix_fmt", "yuv420p");
        };
    }

    static void deleteTree(Path path) throws IOException {
        if (!Files.exists(path)) {
            return;
        }
        try (var walk = Files.walk(path)) {
            for (Path p : walk.sorted(java.util.Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(p);
            }
        }
    }
}
