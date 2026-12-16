package io.github.efkrdnz.blockphone.client.spotify;

import com.google.gson.JsonObject;
import io.github.efkrdnz.blockphone.client.spotify.SpotifyItems.Collection;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.jetbrains.annotations.Nullable;

/** The player's Liked Songs and playlists. */
public class SpotifyLibraryScreen extends SpotifyBaseScreen {
    private static final int PAGE = 50;
    private final List<Collection> playlists = new ArrayList<>();
    private boolean loading;
    private boolean more = true;
    @Nullable
    private Text problem;

    public SpotifyLibraryScreen(Screen parent) {
        super(Text.translatable("spotify.blockphone.library"), parent);
        loadMore();
    }

    private void loadMore() {
        if (loading || !more) {
            return;
        }
        loading = true;
        SpotifyApi.async("GET", "/me/playlists?limit=" + PAGE + "&offset=" + playlists.size(), null, json -> {
            loading = false;
            if (!json.isJsonObject()) {
                more = false;
                return;
            }
            JsonObject page = json.getAsJsonObject();
            for (JsonObject o : SpotifyJson.objects(SpotifyJson.array(page, "items"))) {
                Collection playlist = Collection.playlist(o);
                if (playlist != null) {
                    playlists.add(playlist);
                }
            }
            more = !SpotifyJson.string(page, "next").isEmpty();
        }, e -> {
            loading = false;
            more = false;
            problem = SpotifyPlayer.problem(e);
        });
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        int y = top + 3;
        Collection liked = Collection.liked();
        y = collectionRow(ctx, liked, left, y, width, mouseX, mouseY, () -> client.setScreen(new SpotifyCollectionScreen(this, liked)));
        y += 2;
        y += drawHeading(ctx, Text.translatable("spotify.blockphone.playlists_heading"), left + 4, y);
        for (Collection playlist : playlists) {
            y = collectionRow(ctx, playlist, left, y, width, mouseX, mouseY,
                    () -> client.setScreen(new SpotifyCollectionScreen(this, playlist)));
        }
        if (problem != null) {
            y += drawWrapped(ctx, problem, left + 6, y + 4, width - 12, 0xFFFF8080) + 8;
        } else if (loading) {
            centered(ctx, Text.translatable("spotify.blockphone.loading").getString(), y + 6, MUTED);
            y += 20;
        } else if (playlists.isEmpty()) {
            y += drawWrapped(ctx, Text.translatable("spotify.blockphone.no_playlists"), left + 6, y + 4, width - 12, MUTED) + 8;
        } else if (more) {
            pill(ctx, Text.translatable("spotify.blockphone.more"), left + 20, y + 3, width - 40, 0xFF3A3A48, TEXT, mouseX, mouseY,
                    this::loadMore);
            y += 22;
        }
        return y - top + 4;
    }
}
