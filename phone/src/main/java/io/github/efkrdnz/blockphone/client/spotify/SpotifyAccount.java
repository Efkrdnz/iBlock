package io.github.efkrdnz.blockphone.client.spotify;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import io.github.efkrdnz.blockphone.BlockPhone;
import java.io.IOException;
import java.io.OutputStream;
import java.io.Reader;
import java.io.Writer;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.Util;
import org.jetbrains.annotations.Nullable;

/**
 * Logging in to Spotify with its own sign-in page (OAuth with PKCE, so no secret is needed),
 * and keeping the tokens. The page opens in the player's web browser; when they agree, Spotify
 * sends the browser back to a tiny server on this computer ({@link #REDIRECT_URI}) that takes
 * the code. Tokens are saved in {@code blockphone/spotify.json}, so the player stays logged in.
 */
public final class SpotifyAccount {
    public static final int PORT = 43821;
    public static final String REDIRECT_URI = "http://127.0.0.1:" + PORT + "/callback";
    public static final String DASHBOARD = "https://developer.spotify.com/dashboard";
    /** Overridable for testing against a stand-in server. */
    static final String ACCOUNTS = System.getProperty("blockphone.spotify.accounts", "https://accounts.spotify.com");
    private static final String SCOPES = String.join(" ",
            "user-read-private", "user-read-playback-state", "user-modify-playback-state", "user-read-currently-playing",
            "playlist-read-private", "playlist-read-collaborative", "user-library-read", "user-library-modify");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final SecureRandom RANDOM = new SecureRandom();

    public enum Status {
        /** No Client ID entered yet. */
        NEEDS_SETUP,
        LOGGED_OUT,
        /** The sign-in page is open in the web browser. */
        WAITING,
        LOGGED_IN
    }

    /** The saved file's shape. */
    private static final class Stored {
        String clientId = "";
        String refreshToken = "";
        String accessToken = "";
        long expiresAt;
        String userId = "";
        String displayName = "";
        String product = "";
    }

    private static Stored data;
    private static boolean waiting;
    @Nullable
    private static String loginUrl;
    @Nullable
    private static String error;
    @Nullable
    private static HttpServer server;
    @Nullable
    private static CompletableFuture<String> refreshing;

    private SpotifyAccount() {
    }

    private static synchronized Stored data() {
        if (data == null) {
            data = new Stored();
            Path file = file();
            if (Files.exists(file)) {
                try (Reader reader = Files.newBufferedReader(file)) {
                    Stored read = GSON.fromJson(reader, Stored.class);
                    if (read != null) {
                        data = read;
                    }
                } catch (Exception e) {
                    BlockPhone.LOGGER.warn("Could not read {}", file, e);
                }
            }
            if (data.clientId == null || data.clientId.isBlank()) {
                data.clientId = System.getProperty("blockphone.spotify.clientId", "");
            }
        }
        return data;
    }

    private static synchronized void save() {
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
        return MinecraftClient.getInstance().runDirectory.toPath().resolve("blockphone").resolve("spotify.json");
    }

    public static Status status() {
        Stored d = data();
        if (d.clientId.isBlank()) {
            return Status.NEEDS_SETUP;
        }
        if (!d.refreshToken.isBlank()) {
            return Status.LOGGED_IN;
        }
        return waiting ? Status.WAITING : Status.LOGGED_OUT;
    }

    public static boolean loggedIn() {
        return status() == Status.LOGGED_IN;
    }

    public static String clientId() {
        return data().clientId;
    }

    /** Sets the Client ID from the player's Spotify developer app; a new one logs out. */
    public static void setClientId(String id) {
        String clean = id.trim();
        if (!clean.equals(data().clientId)) {
            logOut();
            data().clientId = clean;
            save();
        }
    }

    public static String displayName() {
        Stored d = data();
        return d.displayName.isBlank() ? d.userId : d.displayName;
    }

    public static String userId() {
        return data().userId;
    }

    /** Whether the account has Premium, which Spotify needs for playback controls. */
    public static boolean premium() {
        return "premium".equals(data().product);
    }

    public static String product() {
        return data().product;
    }

    /** The last login problem, shown on the login page; null if none. */
    public static @Nullable String error() {
        return error;
    }

    /** The sign-in address, so the player can copy it if no browser opened. */
    public static @Nullable String loginUrl() {
        return waiting ? loginUrl : null;
    }

    /** Opens Spotify's sign-in page in the web browser and waits for the answer. */
    public static void startLogin() {
        String clientId = data().clientId;
        if (clientId.isBlank()) {
            return;
        }
        error = null;
        stopServer();
        String verifier = randomString(64);
        String state = randomString(16);
        try {
            HttpServer created = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), PORT), 0);
            created.createContext("/callback", exchange -> {
                Map<String, String> query = parseQuery(exchange.getRequestURI().getRawQuery());
                boolean ok = state.equals(query.get("state")) && query.containsKey("code");
                String page = ok ? page("Logged in to Spotify", "You can close this tab and go back to Minecraft.")
                        : page("Could not log in", "Go back to Minecraft and try again.");
                byte[] bytes = page.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "text/html; charset=utf-8");
                exchange.sendResponseHeaders(200, bytes.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(bytes);
                }
                if (!state.equals(query.get("state"))) {
                    return; // Not our request: keep waiting.
                }
                MinecraftClient.getInstance().execute(SpotifyAccount::stopServer);
                if (ok) {
                    exchangeCode(clientId, query.get("code"), verifier);
                } else {
                    String reason = query.getOrDefault("error", "unknown");
                    finishLogin("access_denied".equals(reason) ? "spotify.blockphone.login.denied" : "spotify.blockphone.login.failed");
                }
            });
            created.start();
            server = created;
        } catch (IOException e) {
            BlockPhone.LOGGER.warn("Could not listen on port {} for the Spotify login", PORT, e);
            error = "spotify.blockphone.login.port";
            return;
        }
        loginUrl = ACCOUNTS + "/authorize?response_type=code"
                + "&client_id=" + encode(clientId)
                + "&scope=" + encode(SCOPES)
                + "&redirect_uri=" + encode(REDIRECT_URI)
                + "&code_challenge_method=S256"
                + "&code_challenge=" + challenge(verifier)
                + "&state=" + state;
        waiting = true;
        Util.getOperatingSystem().open(loginUrl);
    }

    /** Stops waiting for the sign-in page. */
    public static void cancelLogin() {
        waiting = false;
        stopServer();
    }

    private static void stopServer() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
    }

    private static void exchangeCode(String clientId, String code, String verifier) {
        SpotifyApi.EXECUTOR.execute(() -> {
            try {
                JsonObject tokens = tokenRequest("grant_type=authorization_code"
                        + "&code=" + encode(code)
                        + "&redirect_uri=" + encode(REDIRECT_URI)
                        + "&client_id=" + encode(clientId)
                        + "&code_verifier=" + encode(verifier));
                synchronized (SpotifyAccount.class) {
                    storeTokens(tokens);
                }
                JsonObject me = SpotifyApi.get("/me").getAsJsonObject();
                synchronized (SpotifyAccount.class) {
                    Stored d = data();
                    d.userId = SpotifyJson.string(me, "id");
                    d.displayName = SpotifyJson.string(me, "display_name");
                    d.product = SpotifyJson.string(me, "product");
                    save();
                }
                finishLogin(null);
            } catch (Exception e) {
                BlockPhone.LOGGER.warn("Spotify login failed", e);
                synchronized (SpotifyAccount.class) {
                    data().refreshToken = "";
                    data().accessToken = "";
                    save();
                }
                finishLogin(e instanceof SpotifyApi.ApiException api && api.status == 403
                        ? "spotify.blockphone.login.not_allowed" : "spotify.blockphone.login.failed");
            }
        });
    }

    private static void finishLogin(@Nullable String problem) {
        MinecraftClient.getInstance().execute(() -> {
            waiting = false;
            error = problem;
            if (problem == null) {
                SpotifyPlayer.refreshSoon();
            }
        });
    }

    /** Forgets the tokens on this computer. */
    public static void logOut() {
        cancelLogin();
        synchronized (SpotifyAccount.class) {
            Stored d = data();
            d.refreshToken = "";
            d.accessToken = "";
            d.expiresAt = 0;
            d.userId = "";
            d.displayName = "";
            d.product = "";
            save();
        }
        SpotifyPlayer.reset();
    }

    /**
     * A valid access token, refreshing it first if it is about to run out. Blocks, so call it
     * off the game thread.
     */
    static String accessToken() throws Exception {
        CompletableFuture<String> pending;
        synchronized (SpotifyAccount.class) {
            Stored d = data();
            if (d.refreshToken.isBlank()) {
                throw new SpotifyApi.ApiException(401, "NOT_LOGGED_IN", "Not logged in");
            }
            if (!d.accessToken.isBlank() && System.currentTimeMillis() < d.expiresAt - 60_000) {
                return d.accessToken;
            }
            if (refreshing == null) {
                refreshing = new CompletableFuture<>();
                pending = null;
            } else {
                pending = refreshing;
            }
        }
        if (pending != null) {
            return pending.get();
        }
        CompletableFuture<String> mine = refreshing;
        try {
            String token = refresh();
            mine.complete(token);
            return token;
        } catch (Exception e) {
            mine.completeExceptionally(e);
            throw e;
        } finally {
            synchronized (SpotifyAccount.class) {
                refreshing = null;
            }
        }
    }

    /** Marks the access token as used up, after Spotify turned it down. */
    static synchronized void expireToken() {
        data().expiresAt = 0;
    }

    private static String refresh() throws Exception {
        String clientId;
        String refreshToken;
        synchronized (SpotifyAccount.class) {
            clientId = data().clientId;
            refreshToken = data().refreshToken;
        }
        try {
            JsonObject tokens = tokenRequest("grant_type=refresh_token"
                    + "&refresh_token=" + encode(refreshToken)
                    + "&client_id=" + encode(clientId));
            synchronized (SpotifyAccount.class) {
                storeTokens(tokens);
                return data().accessToken;
            }
        } catch (SpotifyApi.ApiException e) {
            if (e.status == 400 || e.status == 401) {
                // The login was taken back (or the Client ID changed): log out.
                MinecraftClient.getInstance().execute(() -> {
                    logOut();
                    error = "spotify.blockphone.login.expired";
                });
            }
            throw e;
        }
    }

    private static void storeTokens(JsonObject tokens) {
        Stored d = data();
        d.accessToken = SpotifyJson.string(tokens, "access_token");
        String refreshToken = SpotifyJson.string(tokens, "refresh_token");
        if (!refreshToken.isBlank()) {
            d.refreshToken = refreshToken; // Spotify may hand out a new one each time.
        }
        d.expiresAt = System.currentTimeMillis() + SpotifyJson.integer(tokens, "expires_in", 3600) * 1000L;
        save();
    }

    private static JsonObject tokenRequest(String form) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(ACCOUNTS + "/api/token"))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form))
                .build();
        HttpResponse<String> response = SpotifyApi.HTTP.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            BlockPhone.LOGGER.warn("Spotify token request failed: {} {}", response.statusCode(), response.body());
            throw new SpotifyApi.ApiException(response.statusCode(), "TOKEN", response.body());
        }
        return JsonParser.parseString(response.body()).getAsJsonObject();
    }

    private static String randomString(int bytes) {
        byte[] buffer = new byte[bytes];
        RANDOM.nextBytes(buffer);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(buffer);
    }

    private static String challenge(String verifier) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static Map<String, String> parseQuery(@Nullable String query) {
        Map<String, String> map = new HashMap<>();
        if (query == null) {
            return map;
        }
        for (String part : query.split("&")) {
            int eq = part.indexOf('=');
            if (eq > 0) {
                map.put(URLDecoder.decode(part.substring(0, eq), StandardCharsets.UTF_8),
                        URLDecoder.decode(part.substring(eq + 1), StandardCharsets.UTF_8));
            }
        }
        return map;
    }

    private static String page(String heading, String text) {
        return "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><title>" + heading + "</title></head>"
                + "<body style=\"background:#15151c;color:#fff;font-family:monospace;text-align:center;padding-top:15vh\">"
                + "<h1 style=\"color:#1ed760\">" + heading + "</h1><p>" + text + "</p></body></html>";
    }
}
