package io.github.efkrdnz.blockphone.client.spotify;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.efkrdnz.blockphone.BlockPhone;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import net.minecraft.client.MinecraftClient;
import org.jetbrains.annotations.Nullable;

/** Calls to Spotify's Web API, on background threads; results come back on the game thread. */
public final class SpotifyApi {
    static final String API = System.getProperty("blockphone.spotify.api", "https://api.spotify.com/v1");
    static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    static final ExecutorService EXECUTOR = Executors.newFixedThreadPool(3, runnable -> {
        Thread thread = new Thread(runnable, "BlockPhone Spotify");
        thread.setDaemon(true);
        return thread;
    });

    private SpotifyApi() {
    }

    /** A call Spotify turned down. {@code reason} is Spotify's code, such as PREMIUM_REQUIRED. */
    public static final class ApiException extends Exception {
        public final int status;
        public final String reason;

        public ApiException(int status, String reason, String message) {
            super(status + " " + reason + ": " + message);
            this.status = status;
            this.reason = reason;
        }
    }

    static JsonElement get(String path) throws Exception {
        return send("GET", path, null);
    }

    /**
     * Sends a request and returns the reply's JSON (JsonNull for an empty reply). Blocks: call
     * it on {@link #EXECUTOR}. A turned-down token is refreshed and the call tried once more.
     */
    static JsonElement send(String method, String path, @Nullable JsonObject body) throws Exception {
        for (int attempt = 0; ; attempt++) {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(path.startsWith("http") ? path : API + path))
                    .timeout(Duration.ofSeconds(15))
                    .header("Authorization", "Bearer " + SpotifyAccount.accessToken());
            HttpRequest.BodyPublisher publisher = body == null
                    ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body.toString());
            if (body != null) {
                builder.header("Content-Type", "application/json");
            }
            if (method.equals("GET")) {
                builder.GET();
            } else {
                builder.method(method, publisher);
            }
            HttpResponse<String> response = HTTP.send(builder.build(), HttpResponse.BodyHandlers.ofString());
            int status = response.statusCode();
            if (status == 401 && attempt == 0) {
                SpotifyAccount.expireToken();
                continue;
            }
            String text = response.body();
            if (status >= 200 && status < 300) {
                if (text == null || text.isBlank()) {
                    return JsonNull.INSTANCE;
                }
                try {
                    return JsonParser.parseString(text);
                } catch (Exception e) {
                    return JsonNull.INSTANCE; // Some player calls answer with plain text.
                }
            }
            String reason = "";
            String message = text == null ? "" : text;
            try {
                JsonObject error = SpotifyJson.object(JsonParser.parseString(text).getAsJsonObject(), "error");
                reason = SpotifyJson.string(error, "reason");
                message = SpotifyJson.string(error, "message");
            } catch (Exception ignored) {
                // Not JSON.
            }
            if (status == 429) {
                reason = "RATE_LIMITED";
            }
            BlockPhone.LOGGER.debug("Spotify {} {} -> {} {} {}", method, path, status, reason, message);
            throw new ApiException(status, reason, message);
        }
    }

    /**
     * Runs a request in the background, then {@code done} or {@code failed} on the game thread.
     */
    static void async(Call call, Consumer<JsonElement> done, @Nullable Consumer<Exception> failed) {
        CompletableFuture.runAsync(() -> {
            try {
                JsonElement result = call.run();
                MinecraftClient.getInstance().execute(() -> done.accept(result));
            } catch (Exception e) {
                if (!(e instanceof ApiException)) {
                    BlockPhone.LOGGER.warn("Spotify request failed", e);
                }
                if (failed != null) {
                    MinecraftClient.getInstance().execute(() -> failed.accept(e));
                }
            }
        }, EXECUTOR);
    }

    static void async(String method, String path, @Nullable JsonObject body, Consumer<JsonElement> done,
                      @Nullable Consumer<Exception> failed) {
        async(() -> send(method, path, body), done, failed);
    }

    @FunctionalInterface
    interface Call {
        JsonElement run() throws Exception;
    }
}
