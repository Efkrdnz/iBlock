package io.github.efkrdnz.blockphone.client.spotify;

import com.google.gson.JsonObject;
import io.github.efkrdnz.blockphone.client.spotify.SpotifyItems.Collection;
import io.github.efkrdnz.blockphone.client.spotify.SpotifyItems.Track;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/** Searching Spotify for songs, albums and playlists. */
public class SpotifySearchScreen extends SpotifyBaseScreen {
    private static String lastQuery = "";
    private static final List<Track> TRACKS = new ArrayList<>();
    private static final List<Collection> ALBUMS = new ArrayList<>();
    private static final List<Collection> PLAYLISTS = new ArrayList<>();

    private TextFieldWidget field;
    private String query = lastQuery;
    private boolean loading;
    @Nullable
    private Text problem;
    private int searchId;

    public SpotifySearchScreen(Screen parent) {
        super(Text.translatable("spotify.blockphone.search"), parent);
    }

    @Override
    protected void init() {
        super.init();
        field = new TextFieldWidget(textRenderer, frame.screenLeft() + 4, appTop() + 3, frame.screenWidth() - 8, 12,
                Text.translatable("spotify.blockphone.search_hint"));
        field.setMaxLength(100);
        field.setText(query);
        field.setPlaceholder(Text.translatable("spotify.blockphone.search_hint"));
        field.setChangedListener(value -> query = value);
        addDrawableChild(field);
        setInitialFocus(field);
    }

    @Override
    protected int scrollTop() {
        return appTop() + 18;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) && field.isFocused()) {
            search();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void search() {
        String q = query.trim();
        if (q.isEmpty()) {
            return;
        }
        lastQuery = q;
        loading = true;
        problem = null;
        scroll = 0;
        int id = ++searchId;
        // Spotify gives at most 10 of each kind per search.
        SpotifyApi.async("GET", "/search?type=track,album,playlist&limit=10&q=" + SpotifyAccount.encode(q), null, json -> {
            if (id != searchId) {
                return;
            }
            loading = false;
            TRACKS.clear();
            ALBUMS.clear();
            PLAYLISTS.clear();
            if (!json.isJsonObject()) {
                return;
            }
            JsonObject result = json.getAsJsonObject();
            for (JsonObject o : SpotifyJson.objects(SpotifyJson.array(SpotifyJson.object(result, "tracks"), "items"))) {
                Track track = Track.of(o);
                if (track != null) {
                    TRACKS.add(track);
                }
            }
            for (JsonObject o : SpotifyJson.objects(SpotifyJson.array(SpotifyJson.object(result, "albums"), "items"))) {
                Collection album = Collection.album(o);
                if (album != null) {
                    ALBUMS.add(album);
                }
            }
            for (JsonObject o : SpotifyJson.objects(SpotifyJson.array(SpotifyJson.object(result, "playlists"), "items"))) {
                Collection playlist = Collection.playlist(o);
                if (playlist != null) {
                    PLAYLISTS.add(playlist);
                }
            }
        }, e -> {
            if (id == searchId) {
                loading = false;
                problem = SpotifyPlayer.problem(e);
            }
        });
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        int y = top;
        if (loading) {
            centered(ctx, Text.translatable("spotify.blockphone.loading").getString(), y + 20, MUTED);
            return 40;
        }
        if (problem != null) {
            return drawWrapped(ctx, problem, left + 6, y + 10, width - 12, 0xFFFF8080) + 14;
        }
        if (TRACKS.isEmpty() && ALBUMS.isEmpty() && PLAYLISTS.isEmpty()) {
            y += 10;
            y += drawWrapped(ctx, Text.translatable(lastQuery.isEmpty() ? "spotify.blockphone.search_tip" : "spotify.blockphone.no_results"),
                    left + 6, y, width - 12, MUTED);
            return y - top + 6;
        }
        if (!TRACKS.isEmpty()) {
            y += drawHeading(ctx, Text.translatable("spotify.blockphone.songs_heading"), left + 4, y);
            List<String> uris = TRACKS.stream().map(Track::uri).toList();
            for (int i = 0; i < TRACKS.size(); i++) {
                int index = i;
                y = trackRow(ctx, TRACKS.get(i), true, left, y, width, mouseX, mouseY, () -> SpotifyPlayer.playTracks(uris, index));
            }
            y += 4;
        }
        if (!ALBUMS.isEmpty()) {
            y += drawHeading(ctx, Text.translatable("spotify.blockphone.albums_heading"), left + 4, y);
            for (Collection album : ALBUMS) {
                y = collectionRow(ctx, album, left, y, width, mouseX, mouseY,
                        () -> client.setScreen(new SpotifyCollectionScreen(this, album)));
            }
            y += 4;
        }
        if (!PLAYLISTS.isEmpty()) {
            y += drawHeading(ctx, Text.translatable("spotify.blockphone.playlists_heading"), left + 4, y);
            for (Collection playlist : PLAYLISTS) {
                y = collectionRow(ctx, playlist, left, y, width, mouseX, mouseY,
                        () -> client.setScreen(new SpotifyCollectionScreen(this, playlist)));
            }
        }
        return y - top + 4;
    }
}
