package io.github.efkrdnz.blockphone.client.spotify;

import io.github.efkrdnz.blockphone.client.screen.ScrollingAppScreen;
import io.github.efkrdnz.blockphone.client.spotify.SpotifyItems.Collection;
import io.github.efkrdnz.blockphone.client.spotify.SpotifyItems.Track;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;

/**
 * Shared parts of the Spotify pages: rows of songs and playlists, pill buttons, a small
 * now-playing bar at the bottom, and the note after a button (such as "Needs Premium").
 */
abstract class SpotifyBaseScreen extends ScrollingAppScreen {
    static final int ACCENT = 0xFF17924A;
    static final int GREEN = SpotifyIcons.GREEN;
    static final int ROW = 20;
    static final int MINI = 18;

    /** Where the mouse was when last clicked, for bars that seek or set the volume. */
    protected double clickX;

    protected SpotifyBaseScreen(Text title, Screen parent) {
        super(title, parent, ACCENT);
    }

    /** Whether the small now-playing bar shows at the bottom. */
    protected boolean miniPlayer() {
        return SpotifyAccount.loggedIn() && SpotifyPlayer.track() != null;
    }

    @Override
    protected int scrollBottom() {
        return super.scrollBottom() - (miniPlayer() ? MINI : 0);
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        if (SpotifyAccount.loggedIn()) {
            SpotifyPlayer.watch();
        }
        super.render(ctx, mouseX, mouseY, delta);
    }

    @Override
    protected void renderFixed(DrawContext ctx, int mouseX, int mouseY) {
        int bottom = frame.screenBottom();
        Track track = SpotifyPlayer.track();
        if (miniPlayer() && track != null) {
            int left = frame.screenLeft();
            int right = frame.screenRight();
            int top = bottom - MINI;
            boolean hover = mouseX >= left && mouseX < right - 16 && mouseY >= top && mouseY < bottom;
            ctx.fill(left, top, right, bottom, hover ? 0xFF2C2C38 : 0xFF23232D);
            ctx.fill(left, top, right, top + 1, 0xFF0B0B10);
            int duration = track.durationMs();
            if (duration > 0) {
                int w = (int) ((right - left) * (SpotifyPlayer.progressMs() / (double) duration));
                ctx.fill(left, bottom - 1, left + w, bottom, GREEN);
            }
            SpotifyArt.draw(ctx, track.smallImage(), left + 2, top + 2, 14);
            int textW = right - left - 38;
            line(ctx, track.name(), left + 19, top + 2, textW, TEXT);
            line(ctx, track.artists(), left + 19, top + 10, textW, MUTED);
            hit(left, top, right - left - 16, MINI, this::openNowPlaying);
            iconButton(ctx, SpotifyPlayer.playing() ? SpotifyIcons.PAUSE : SpotifyIcons.PLAY, right - 12, top + 6,
                    TEXT, mouseX, mouseY, SpotifyPlayer::togglePlay);
            bottom = top;
        }
        Text message = SpotifyPlayer.message();
        if (message != null) {
            drawNote(ctx, message, bottom);
        }
    }

    /** A dark note over the bottom of the screen. */
    protected void drawNote(DrawContext ctx, Text message, int bottom) {
        var lines = textRenderer.wrapLines(message, frame.screenWidth() - 12);
        int h = lines.size() * 9 + 5;
        int top = bottom - h - 3;
        ctx.fill(frame.screenLeft() + 3, top, frame.screenRight() - 3, bottom - 3, 0xF0101014);
        ctx.fill(frame.screenLeft() + 3, top, frame.screenLeft() + 4, bottom - 3, GREEN);
        int y = top + 3;
        for (OrderedText line : lines) {
            ctx.drawText(textRenderer, line, frame.screenLeft() + 7, y, TEXT, false);
            y += 9;
        }
    }

    /** Opens the Now Playing page, or goes back to it if it is underneath. */
    protected void openNowPlaying() {
        Screen screen = this;
        while (screen instanceof SpotifyBaseScreen base) {
            if (base instanceof SpotifyScreen) {
                client.setScreen(base);
                return;
            }
            screen = base.parent;
        }
        client.setScreen(new SpotifyScreen(this));
    }

    /** Text cut to fit {@code width}, with "..." when cut. */
    protected void line(DrawContext ctx, String text, int x, int y, int width, int color) {
        String shown = text;
        if (textRenderer.getWidth(shown) > width) {
            shown = textRenderer.trimToWidth(shown, Math.max(0, width - textRenderer.getWidth("..."))) + "...";
        }
        ctx.drawText(textRenderer, shown, x, y, color, false);
    }

    protected void centered(DrawContext ctx, String text, int y, int color) {
        int width = frame.screenWidth() - 8;
        String shown = textRenderer.getWidth(text) > width ? textRenderer.trimToWidth(text, width - 6) + "..." : text;
        ctx.drawText(textRenderer, shown, frame.screenLeft() + (frame.screenWidth() - textRenderer.getWidth(shown)) / 2, y, color, false);
    }

    /** A rounded pill button. */
    protected void pill(DrawContext ctx, Text label, int x, int y, int w, int color, int textColor, int mouseX, int mouseY,
                        Runnable action) {
        int h = 14;
        boolean hover = hovered(x, y, w, h, mouseX, mouseY);
        int fill = hover ? brighter(color) : color;
        ctx.fill(x + 1, y, x + w - 1, y + h, fill);
        ctx.fill(x, y + 1, x + w, y + h - 1, fill);
        int tw = textRenderer.getWidth(label);
        ctx.drawText(textRenderer, label, x + (w - tw) / 2, y + 3, textColor, false);
        hit(x, y, w, h, action);
    }

    protected void iconButton(DrawContext ctx, String[] icon, int x, int y, int color, int mouseX, int mouseY, Runnable action) {
        boolean hover = hovered(x - 2, y - 2, 11, 11, mouseX, mouseY);
        SpotifyIcons.draw(ctx, icon, x, y, hover ? brighter(color) : color);
        hit(x - 3, y - 3, 13, 13, action);
    }

    private static int brighter(int color) {
        int r = Math.min(255, ((color >> 16) & 0xFF) + 30);
        int g = Math.min(255, ((color >> 8) & 0xFF) + 30);
        int b = Math.min(255, (color & 0xFF) + 30);
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    /** A song: cover, name and artists. Green when it is the one playing. */
    protected int trackRow(DrawContext ctx, Track track, boolean cover, int left, int y, int width, int mouseX, int mouseY,
                           Runnable action) {
        if (visible(y, ROW)) {
            boolean hover = hovered(left, y, width, ROW - 1, mouseX, mouseY);
            if (hover) {
                ctx.fill(left + 1, y, left + width - 1, y + ROW - 1, 0xFF23232D);
            }
            Track now = SpotifyPlayer.track();
            boolean current = now != null && now.uri().equals(track.uri());
            int textX = left + 4;
            if (cover) {
                SpotifyArt.draw(ctx, track.smallImage(), left + 3, y + 2, 16);
                textX = left + 22;
            }
            int textW = left + width - textX - 4;
            line(ctx, track.name(), textX, y + 2, textW, current ? GREEN : TEXT);
            line(ctx, track.artists(), textX, y + 11, textW, MUTED);
            hit(left, y, width, ROW - 1, action);
        }
        return y + ROW;
    }

    /** A playlist or album: cover, name and who made it. */
    protected int collectionRow(DrawContext ctx, Collection item, int left, int y, int width, int mouseX, int mouseY,
                                Runnable action) {
        if (visible(y, ROW + 2)) {
            boolean hover = hovered(left, y, width, ROW + 1, mouseX, mouseY);
            if (hover) {
                ctx.fill(left + 1, y, left + width - 1, y + ROW + 1, 0xFF23232D);
            }
            if (item.kind() == SpotifyItems.Kind.LIKED) {
                ctx.fill(left + 3, y + 2, left + 21, y + 20, 0xFF5038A8);
                SpotifyIcons.draw(ctx, SpotifyIcons.HEART, left + 9, y + 8, TEXT);
            } else {
                SpotifyArt.draw(ctx, item.image(), left + 3, y + 2, 18);
            }
            int textX = left + 25;
            int textW = left + width - textX - 4;
            line(ctx, name(item), textX, y + 3, textW, TEXT);
            line(ctx, subtitle(item), textX, y + 12, textW, MUTED);
            hit(left, y, width, ROW + 1, action);
        }
        return y + ROW + 2;
    }

    static String name(Collection item) {
        return item.kind() == SpotifyItems.Kind.LIKED ? Text.translatable("spotify.blockphone.liked_songs").getString() : item.name();
    }

    static String subtitle(Collection item) {
        String kind = Text.translatable(switch (item.kind()) {
            case PLAYLIST, LIKED -> "spotify.blockphone.playlist";
            case ALBUM -> "spotify.blockphone.album";
        }).getString();
        String by = item.subtitle().isEmpty() ? kind : kind + " · " + item.subtitle();
        return item.count() >= 0 ? by + " · " + Text.translatable("spotify.blockphone.songs", item.count()).getString() : by;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        clickX = mouseX;
        return super.mouseClicked(mouseX, mouseY, button);
    }
}
