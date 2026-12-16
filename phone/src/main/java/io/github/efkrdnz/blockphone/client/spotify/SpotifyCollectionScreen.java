package io.github.efkrdnz.blockphone.client.spotify;

import com.google.gson.JsonObject;
import io.github.efkrdnz.blockphone.client.spotify.SpotifyItems.Collection;
import io.github.efkrdnz.blockphone.client.spotify.SpotifyItems.Kind;
import io.github.efkrdnz.blockphone.client.spotify.SpotifyItems.Track;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.jetbrains.annotations.Nullable;

/** A playlist, album or Liked Songs: play it all, or start from a song. */
public class SpotifyCollectionScreen extends SpotifyBaseScreen {
    private static final int PAGE = 50;
    private final Collection item;
    private final List<Track> tracks = new ArrayList<>();
    private boolean loading;
    private boolean more = true;
    @Nullable
    private Text problem;

    public SpotifyCollectionScreen(Screen parent, Collection item) {
        super(Text.literal(name(item)), parent);
        this.item = item;
        loadMore();
    }

    private String path() {
        return switch (item.kind()) {
            case PLAYLIST -> "/playlists/" + item.id() + "/items";
            case ALBUM -> "/albums/" + item.id() + "/tracks";
            case LIKED -> "/me/tracks";
        } + "?limit=" + PAGE + "&offset=" + tracks.size();
    }

    private void loadMore() {
        if (loading || !more) {
            return;
        }
        loading = true;
        SpotifyApi.async("GET", path(), null, json -> {
            loading = false;
            if (!json.isJsonObject()) {
                more = false;
                return;
            }
            JsonObject page = json.getAsJsonObject();
            for (JsonObject o : SpotifyJson.objects(SpotifyJson.array(page, "items"))) {
                Track track;
                if (item.kind() == Kind.ALBUM) {
                    track = Track.of(o);
                    if (track != null) {
                        track = track.withImages(item.image(), item.image(), item.name());
                    }
                } else {
                    // Playlist entries hold the song under "item" (it was "track" before 2026).
                    JsonObject inner = SpotifyJson.object(o, "item");
                    track = Track.of(inner != null ? inner : SpotifyJson.object(o, "track"));
                }
                if (track != null) {
                    tracks.add(track);
                }
            }
            more = !SpotifyJson.string(page, "next").isEmpty();
        }, e -> {
            loading = false;
            more = false;
            problem = e instanceof SpotifyApi.ApiException api && api.status == 403 && item.kind() == Kind.PLAYLIST
                    ? Text.translatable("spotify.blockphone.not_your_playlist") : SpotifyPlayer.problem(e);
        });
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        int y = top + 4;
        int size = 36;
        if (item.kind() == Kind.LIKED) {
            ctx.fill(left + 4, y, left + 4 + size, y + size, 0xFF5038A8);
            ctx.getMatrices().push();
            ctx.getMatrices().translate(left + 4 + 11, y + 11, 0);
            ctx.getMatrices().scale(2, 2, 1);
            SpotifyIcons.draw(ctx, SpotifyIcons.HEART, 0, 0, TEXT);
            ctx.getMatrices().pop();
        } else {
            SpotifyArt.draw(ctx, item.image(), left + 4, y, size);
        }
        int textX = left + size + 8;
        int textW = left + width - textX - 4;
        line(ctx, name(item), textX, y + 1, textW, TEXT);
        line(ctx, subtitle(item), textX, y + 11, textW, MUTED);
        pill(ctx, Text.translatable("spotify.blockphone.play"), textX, y + 22, Math.min(textW, 50), GREEN, 0xFF101014,
                mouseX, mouseY, () -> SpotifyPlayer.playCollection(item.uri(), null));
        y += size + 6;
        for (Track track : tracks) {
            y = trackRow(ctx, track, item.kind() != Kind.ALBUM, left, y, width, mouseX, mouseY,
                    () -> SpotifyPlayer.playCollection(item.uri(), track.uri()));
        }
        if (problem != null) {
            y += drawWrapped(ctx, problem, left + 6, y + 4, width - 12, MUTED) + 8;
        } else if (loading) {
            centered(ctx, Text.translatable("spotify.blockphone.loading").getString(), y + 6, MUTED);
            y += 20;
        } else if (tracks.isEmpty()) {
            y += drawWrapped(ctx, Text.translatable("spotify.blockphone.empty"), left + 6, y + 4, width - 12, MUTED) + 8;
        } else if (more) {
            pill(ctx, Text.translatable("spotify.blockphone.more"), left + 20, y + 3, width - 40, 0xFF3A3A48, TEXT, mouseX, mouseY,
                    this::loadMore);
            y += 22;
        }
        return y - top + 4;
    }
}
