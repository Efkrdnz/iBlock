package io.github.efkrdnz.blockphone.client.spotify;

import com.google.gson.JsonObject;
import org.jetbrains.annotations.Nullable;

/** Songs, playlists and albums as the app shows them. */
public final class SpotifyItems {
    /** Size of album covers in lists. */
    static final int SMALL = 64;
    /** Size of the cover on the Now Playing page. */
    static final int LARGE = 300;

    private SpotifyItems() {
    }

    /** A song (or podcast episode). */
    public record Track(String uri, String name, String artists, String album, String smallImage, String largeImage,
                        int durationMs) {
        static @Nullable Track of(@Nullable JsonObject o) {
            if (o == null || SpotifyJson.string(o, "uri").isEmpty()) {
                return null;
            }
            JsonObject album = SpotifyJson.object(o, "album");
            JsonObject show = SpotifyJson.object(o, "show");
            String artists = SpotifyJson.names(SpotifyJson.array(o, "artists"));
            var images = album != null ? SpotifyJson.array(album, "images") : SpotifyJson.array(o, "images");
            if (show != null) {
                artists = SpotifyJson.string(show, "name");
                if (images.isEmpty()) {
                    images = SpotifyJson.array(show, "images");
                }
            }
            return new Track(SpotifyJson.string(o, "uri"), SpotifyJson.string(o, "name"), artists,
                    album != null ? SpotifyJson.string(album, "name") : "",
                    SpotifyJson.image(images, SMALL), SpotifyJson.image(images, LARGE),
                    SpotifyJson.integer(o, "duration_ms", 0));
        }

        /** The same song with a cover taken from its album, for album track lists that have none. */
        Track withImages(String small, String large, String albumName) {
            return new Track(uri, name, artists, albumName, small.isEmpty() ? smallImage : small,
                    large.isEmpty() ? largeImage : large, durationMs);
        }
    }

    public enum Kind {
        PLAYLIST, ALBUM, LIKED
    }

    /** A playlist, an album, or the player's Liked Songs: something that plays as a whole. */
    public record Collection(Kind kind, String id, String uri, String name, String subtitle, String image, int count,
                             boolean ownedByMe) {
        static @Nullable Collection playlist(@Nullable JsonObject o) {
            if (o == null || SpotifyJson.string(o, "id").isEmpty()) {
                return null;
            }
            JsonObject owner = SpotifyJson.object(o, "owner");
            String ownerId = SpotifyJson.string(owner, "id");
            String ownerName = SpotifyJson.string(owner, "display_name");
            // Spotify renamed the track count "tracks" to "items" in 2026; read either.
            JsonObject counts = SpotifyJson.object(o, "items");
            if (counts == null) {
                counts = SpotifyJson.object(o, "tracks");
            }
            boolean mine = ownerId.equals(SpotifyAccount.userId()) || SpotifyJson.bool(o, "collaborative");
            return new Collection(Kind.PLAYLIST, SpotifyJson.string(o, "id"), SpotifyJson.string(o, "uri"),
                    SpotifyJson.string(o, "name"), ownerName.isEmpty() ? ownerId : ownerName,
                    SpotifyJson.image(SpotifyJson.array(o, "images"), SMALL), SpotifyJson.integer(counts, "total", -1), mine);
        }

        static @Nullable Collection album(@Nullable JsonObject o) {
            if (o == null || SpotifyJson.string(o, "id").isEmpty()) {
                return null;
            }
            return new Collection(Kind.ALBUM, SpotifyJson.string(o, "id"), SpotifyJson.string(o, "uri"),
                    SpotifyJson.string(o, "name"), SpotifyJson.names(SpotifyJson.array(o, "artists")),
                    SpotifyJson.image(SpotifyJson.array(o, "images"), SMALL), SpotifyJson.integer(o, "total_tracks", -1), false);
        }

        static Collection liked() {
            return new Collection(Kind.LIKED, "", "spotify:user:" + SpotifyAccount.userId() + ":collection",
                    "", "", "", -1, true);
        }
    }

    /** A place Spotify can play: a computer, phone, speaker... */
    public record Device(String id, String name, String type, boolean active, int volume, boolean restricted) {
        static Device of(JsonObject o) {
            return new Device(SpotifyJson.string(o, "id"), SpotifyJson.string(o, "name"), SpotifyJson.string(o, "type"),
                    SpotifyJson.bool(o, "is_active"), SpotifyJson.integer(o, "volume_percent", -1),
                    SpotifyJson.bool(o, "is_restricted"));
        }
    }

    /** "3:07" for milliseconds. */
    public static String time(int ms) {
        int seconds = Math.max(0, ms / 1000);
        return seconds / 60 + ":" + String.format("%02d", seconds % 60);
    }
}
