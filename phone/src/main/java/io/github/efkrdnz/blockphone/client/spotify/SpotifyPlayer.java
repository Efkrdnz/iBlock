package io.github.efkrdnz.blockphone.client.spotify;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import io.github.efkrdnz.blockphone.client.spotify.SpotifyItems.Device;
import io.github.efkrdnz.blockphone.client.spotify.SpotifyItems.Track;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.text.Text;
import org.jetbrains.annotations.Nullable;

/**
 * What Spotify is playing and the controls for it. Spotify plays on the player's own devices
 * (the Spotify app on their computer or phone), and the phone works as its remote: this asks
 * Spotify every couple of seconds while the app is on screen, and counts the time in between.
 */
public final class SpotifyPlayer {
    /** Ticks between checks while the app is shown. */
    private static final int POLL_TICKS = 40;
    /** How long the app counts as shown after it was last drawn. */
    private static final long WATCH_MS = 3000;
    private static final long MESSAGE_MS = 5000;

    @Nullable
    private static Track track;
    private static int progressMs;
    private static long progressAt;
    private static boolean playing;
    private static boolean shuffle;
    /** "off", "context" or "track". */
    private static String repeat = "off";
    @Nullable
    private static Device device;
    /** Whether the song is in Liked Songs; null while unknown. */
    @Nullable
    private static Boolean liked;
    @Nullable
    private static String likedFor;
    /** Whether Spotify has answered at least once since logging in. */
    private static boolean known;

    private static long lastWatched;
    private static int untilPoll;
    private static boolean polling;
    /** Ignore polls sent before this, so they don't undo a button just pressed. */
    private static long ignoreBefore;
    @Nullable
    private static Text message;
    private static long messageAt;
    /** A volume waiting to be sent, so holding a key sends one request, not twenty. */
    private static int pendingVolume = -1;
    private static int volumeDelay;

    private SpotifyPlayer() {
    }

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> tick());
    }

    /** Called while the app is drawn, so the player keeps up to date. */
    public static void watch() {
        if (System.currentTimeMillis() - lastWatched > WATCH_MS) {
            untilPoll = 0; // Just opened: ask now.
        }
        lastWatched = System.currentTimeMillis();
    }

    /** Asks Spotify again shortly. */
    public static void refreshSoon() {
        untilPoll = Math.min(untilPoll, 8);
    }

    static void reset() {
        track = null;
        device = null;
        playing = false;
        liked = null;
        likedFor = null;
        known = false;
        message = null;
    }

    private static void tick() {
        if (pendingVolume >= 0 && --volumeDelay <= 0) {
            int volume = pendingVolume;
            pendingVolume = -1;
            command("PUT", "/me/player/volume?volume_percent=" + volume, null);
        }
        if (track != null && playing && track.durationMs() > 0 && progressMs() >= track.durationMs()) {
            untilPoll = Math.min(untilPoll, 10); // The song ended: see what is next.
        }
        if (!SpotifyAccount.loggedIn() || System.currentTimeMillis() - lastWatched > WATCH_MS || polling) {
            return;
        }
        if (--untilPoll > 0) {
            return;
        }
        untilPoll = POLL_TICKS;
        poll();
    }

    private static void poll() {
        polling = true;
        long sentAt = System.currentTimeMillis();
        SpotifyApi.async("GET", "/me/player?additional_types=episode", null, json -> {
            polling = false;
            if (sentAt < ignoreBefore) {
                untilPoll = Math.min(untilPoll, 10);
                return;
            }
            known = true;
            if (!json.isJsonObject()) {
                // Nothing is playing anywhere.
                device = null;
                playing = false;
                return;
            }
            JsonObject state = json.getAsJsonObject();
            JsonObject deviceJson = SpotifyJson.object(state, "device");
            device = deviceJson == null ? null : Device.of(deviceJson);
            Track now = Track.of(SpotifyJson.object(state, "item"));
            if (now != null || track == null) {
                track = now;
            }
            playing = SpotifyJson.bool(state, "is_playing");
            shuffle = SpotifyJson.bool(state, "shuffle_state");
            String repeatState = SpotifyJson.string(state, "repeat_state");
            repeat = repeatState.isEmpty() ? "off" : repeatState;
            progressMs = SpotifyJson.integer(state, "progress_ms", 0);
            progressAt = System.currentTimeMillis();
            checkLiked();
        }, e -> {
            polling = false;
            if (e instanceof SpotifyApi.ApiException api && api.status == 429) {
                untilPoll = 200; // Spotify asked us to slow down.
            }
        });
    }

    private static void checkLiked() {
        if (track == null || track.uri().equals(likedFor)) {
            return;
        }
        String uri = track.uri();
        likedFor = uri;
        liked = null;
        if (!uri.startsWith("spotify:track:")) {
            return;
        }
        SpotifyApi.async("GET", "/me/library/contains?uris=" + SpotifyAccount.encode(uri), null, json -> {
            if (uri.equals(likedFor) && json.isJsonArray() && !json.getAsJsonArray().isEmpty()) {
                liked = json.getAsJsonArray().get(0).getAsBoolean();
            }
        }, null);
    }

    // What is playing.

    public static @Nullable Track track() {
        return track;
    }

    public static boolean playing() {
        return playing;
    }

    public static boolean shuffle() {
        return shuffle;
    }

    public static String repeat() {
        return repeat;
    }

    public static @Nullable Device device() {
        return device;
    }

    public static @Nullable Boolean liked() {
        return liked;
    }

    /** Whether Spotify answered yet; until then the app shows "Loading". */
    public static boolean known() {
        return known;
    }

    /** The volume shown: one being sent counts already. */
    public static int volume() {
        if (pendingVolume >= 0) {
            return pendingVolume;
        }
        return device == null ? -1 : device.volume();
    }

    public static int progressMs() {
        int ms = progressMs + (playing ? (int) (System.currentTimeMillis() - progressAt) : 0);
        return track == null ? ms : Math.min(ms, track.durationMs());
    }

    /** A short note about the last button (such as "Needs Premium"), or null. */
    public static @Nullable Text message() {
        return message != null && System.currentTimeMillis() - messageAt < MESSAGE_MS ? message : null;
    }

    private static void say(Text text) {
        message = text;
        messageAt = System.currentTimeMillis();
    }

    // Controls. Each changes what is shown straight away, then tells Spotify.

    public static void togglePlay() {
        if (playing) {
            progressMs = progressMs();
            progressAt = System.currentTimeMillis();
            playing = false;
            command("PUT", "/me/player/pause", null);
        } else {
            progressAt = System.currentTimeMillis();
            playing = true;
            play(null);
        }
    }

    public static void next() {
        command("POST", "/me/player/next", null);
    }

    public static void previous() {
        command("POST", "/me/player/previous", null);
    }

    public static void seek(int ms) {
        progressMs = Math.max(0, ms);
        progressAt = System.currentTimeMillis();
        command("PUT", "/me/player/seek?position_ms=" + progressMs, null);
    }

    public static void toggleShuffle() {
        shuffle = !shuffle;
        command("PUT", "/me/player/shuffle?state=" + shuffle, null);
    }

    /** Off, then the whole playlist or album, then this song. */
    public static void cycleRepeat() {
        repeat = switch (repeat) {
            case "off" -> "context";
            case "context" -> "track";
            default -> "off";
        };
        command("PUT", "/me/player/repeat?state=" + repeat, null);
    }

    public static void setVolume(int volume) {
        pendingVolume = Math.max(0, Math.min(100, volume));
        volumeDelay = 6;
    }

    public static void changeVolume(int by) {
        int now = volume();
        if (now < 0) {
            say(Text.translatable("spotify.blockphone.no_volume"));
            return;
        }
        setVolume(now + by);
    }

    public static void toggleLike() {
        if (track == null || liked == null) {
            return;
        }
        boolean like = !liked;
        liked = like;
        String uri = track.uri();
        SpotifyApi.async(like ? "PUT" : "DELETE", "/me/library?uris=" + SpotifyAccount.encode(uri), null, json -> {
            say(Text.translatable(like ? "spotify.blockphone.liked" : "spotify.blockphone.unliked"));
        }, e -> {
            if (uri.equals(likedFor)) {
                liked = !like;
            }
            fail(e);
        });
    }

    /** Plays a playlist or album from the start, or from {@code trackUri} in it. */
    public static void playCollection(String contextUri, @Nullable String trackUri) {
        JsonObject body = new JsonObject();
        body.addProperty("context_uri", contextUri);
        if (trackUri != null) {
            JsonObject offset = new JsonObject();
            offset.addProperty("uri", trackUri);
            body.add("offset", offset);
        }
        playing = true;
        play(body);
    }

    /** Plays songs from a list (search results), starting at {@code start}. */
    public static void playTracks(List<String> uris, int start) {
        JsonObject body = new JsonObject();
        JsonArray array = new JsonArray();
        uris.forEach(array::add);
        body.add("uris", array);
        JsonObject offset = new JsonObject();
        offset.add("position", new JsonPrimitive(start));
        body.add("offset", offset);
        playing = true;
        play(body);
    }

    /** Moves the music to another device and keeps it playing. */
    public static void transfer(Device target) {
        JsonObject body = new JsonObject();
        JsonArray ids = new JsonArray();
        ids.add(target.id());
        body.add("device_ids", ids);
        body.addProperty("play", true);
        device = target;
        command("PUT", "/me/player", body);
    }

    /** All the devices Spotify knows, for the Devices page. */
    public static void devices(Consumer<List<Device>> done, Consumer<Exception> failed) {
        SpotifyApi.async("GET", "/me/player/devices", null, json -> {
            List<Device> list = new ArrayList<>();
            if (json.isJsonObject()) {
                SpotifyJson.objects(SpotifyJson.array(json.getAsJsonObject(), "devices")).forEach(o -> list.add(Device.of(o)));
            }
            done.accept(list);
        }, failed);
    }

    /**
     * Starts playing. With nothing playing anywhere Spotify needs a device named: then the
     * first one open (the Spotify app on this computer, say) is used.
     */
    private static void play(@Nullable JsonObject body) {
        ignoreBefore = System.currentTimeMillis();
        SpotifyApi.async(() -> {
            try {
                return SpotifyApi.send("PUT", "/me/player/play", body);
            } catch (SpotifyApi.ApiException e) {
                if (e.status != 404) {
                    throw e;
                }
                JsonElement devices = SpotifyApi.get("/me/player/devices");
                List<JsonObject> list = devices.isJsonObject()
                        ? SpotifyJson.objects(SpotifyJson.array(devices.getAsJsonObject(), "devices")) : List.of();
                if (list.isEmpty()) {
                    throw e;
                }
                String id = SpotifyJson.string(list.get(0), "id");
                return SpotifyApi.send("PUT", "/me/player/play?device_id=" + SpotifyAccount.encode(id), body);
            }
        }, json -> afterCommand(), SpotifyPlayer::failCommand);
    }

    private static void command(String method, String path, @Nullable JsonObject body) {
        ignoreBefore = System.currentTimeMillis();
        SpotifyApi.async(method, path, body, json -> afterCommand(), SpotifyPlayer::failCommand);
    }

    private static void afterCommand() {
        ignoreBefore = System.currentTimeMillis();
        untilPoll = 6; // Let Spotify catch up, then show what changed.
    }

    private static void failCommand(Exception e) {
        ignoreBefore = 0;
        untilPoll = 0; // Show how things really are.
        fail(e);
    }

    /** Shows what went wrong, in words the player can act on. */
    static void fail(Exception e) {
        say(problem(e));
    }

    static Text problem(Exception e) {
        if (e instanceof SpotifyApi.ApiException api) {
            if ("PREMIUM_REQUIRED".equals(api.reason) || (api.status == 403 && !SpotifyAccount.premium())) {
                return Text.translatable("spotify.blockphone.premium");
            }
            if (api.status == 404 || "NO_ACTIVE_DEVICE".equals(api.reason)) {
                return Text.translatable("spotify.blockphone.no_device");
            }
            if (api.status == 429) {
                return Text.translatable("spotify.blockphone.slow_down");
            }
            if (api.status == 403) {
                return Text.translatable("spotify.blockphone.not_allowed");
            }
            if (api.status == 401) {
                return Text.translatable("spotify.blockphone.login.expired");
            }
        }
        return Text.translatable("spotify.blockphone.offline");
    }
}
