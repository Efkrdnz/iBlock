package io.github.efkrdnz.blockphone.client.spotify;

import io.github.efkrdnz.blockphone.client.spotify.SpotifyItems.Device;
import io.github.efkrdnz.blockphone.client.spotify.SpotifyItems.Track;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/**
 * The Spotify app's main page: logging in, then what is playing with its controls. Search,
 * the library and devices open from the title bar.
 */
public class SpotifyScreen extends SpotifyBaseScreen {
    private int copied;

    public SpotifyScreen(Screen parent) {
        super(Text.translatable("app.blockphone.spotify"), parent);
    }

    @Override
    protected void init() {
        super.init();
        rebuildButtons();
    }

    private boolean buttonsForLogin = true;

    private void rebuildButtons() {
        buttonsForLogin = !SpotifyAccount.loggedIn();
        clearTitleButtons();
        if (!buttonsForLogin) {
            addTitleButton(SpotifyIcons.DEVICE, () -> client.setScreen(new SpotifyDevicesScreen(this)));
            addTitleButton(SpotifyIcons.LIBRARY, () -> client.setScreen(new SpotifyLibraryScreen(this)));
            addTitleButton(SpotifyIcons.SEARCH, () -> client.setScreen(new SpotifySearchScreen(this)));
        }
    }

    @Override
    public void tick() {
        copied = Math.max(0, copied - 1);
        if (buttonsForLogin == SpotifyAccount.loggedIn()) {
            rebuildButtons();
        }
    }

    @Override
    protected boolean miniPlayer() {
        return false; // This page is the player.
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        return switch (SpotifyAccount.status()) {
            case NEEDS_SETUP -> renderSetup(ctx, left, top, width, mouseX, mouseY);
            case LOGGED_OUT -> renderLogin(ctx, left, top, width, mouseX, mouseY);
            case WAITING -> renderWaiting(ctx, left, top, width, mouseX, mouseY);
            case LOGGED_IN -> renderPlayer(ctx, left, top, width, mouseX, mouseY);
        };
    }

    private int logo(DrawContext ctx, int left, int y, int width) {
        int size = 26;
        int x = left + (width - size) / 2;
        ctx.fill(x + 2, y, x + size - 2, y + size, GREEN);
        ctx.fill(x, y + 2, x + size, y + size - 2, GREEN);
        ctx.fill(x + 1, y + 1, x + size - 1, y + size - 1, GREEN);
        ctx.getMatrices().push();
        ctx.getMatrices().translate(x + 6, y + 6, 0);
        ctx.getMatrices().scale(2, 2, 1);
        SpotifyIcons.draw(ctx, SpotifyIcons.NOTE, 0, 0, 0xFF101014);
        ctx.getMatrices().pop();
        return y + size;
    }

    private int renderSetup(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        int y = logo(ctx, left, top + 10, width) + 8;
        y += drawWrapped(ctx, Text.translatable("spotify.blockphone.setup.intro"), left + 6, y, width - 12, TEXT) + 8;
        pill(ctx, Text.translatable("spotify.blockphone.setup.start"), left + 10, y, width - 20, GREEN, 0xFF101014, mouseX, mouseY,
                () -> client.setScreen(new SpotifySetupScreen(this)));
        return y + 22 - top;
    }

    private int renderLogin(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        int y = logo(ctx, left, top + 10, width) + 8;
        y += drawWrapped(ctx, Text.translatable("spotify.blockphone.login.intro"), left + 6, y, width - 12, TEXT) + 8;
        pill(ctx, Text.translatable("spotify.blockphone.login"), left + 10, y, width - 20, GREEN, 0xFF101014, mouseX, mouseY,
                SpotifyAccount::startLogin);
        y += 20;
        String error = SpotifyAccount.error();
        if (error != null) {
            y += drawWrapped(ctx, Text.translatable(error), left + 6, y, width - 12, 0xFFFF8080) + 6;
        }
        y += drawWrapped(ctx, Text.translatable("spotify.blockphone.login.how"), left + 6, y, width - 12, MUTED) + 6;
        return y - top;
    }

    private int renderWaiting(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        int y = logo(ctx, left, top + 10, width) + 8;
        y += drawWrapped(ctx, Text.translatable("spotify.blockphone.login.waiting"), left + 6, y, width - 12, TEXT) + 8;
        String url = SpotifyAccount.loginUrl();
        if (url != null) {
            pill(ctx, Text.translatable(copied > 0 ? "spotify.blockphone.copied" : "spotify.blockphone.login.copy"),
                    left + 10, y, width - 20, 0xFF3A3A48, TEXT, mouseX, mouseY, () -> {
                        client.keyboard.setClipboard(url);
                        copied = 40;
                    });
            y += 18;
        }
        pill(ctx, Text.translatable("gui.cancel"), left + 10, y, width - 20, 0xFF3A3A48, TEXT, mouseX, mouseY,
                SpotifyAccount::cancelLogin);
        return y + 20 - top;
    }

    private int renderPlayer(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        Track track = SpotifyPlayer.track();
        int y = top + 6;
        if (!SpotifyPlayer.known()) {
            centered(ctx, Text.translatable("spotify.blockphone.loading").getString(), y + 30, MUTED);
            return 60;
        }
        if (track == null) {
            y = logo(ctx, left, y + 4, width) + 8;
            y += drawWrapped(ctx, Text.translatable("spotify.blockphone.nothing"), left + 6, y, width - 12, MUTED) + 8;
            pill(ctx, Text.translatable("spotify.blockphone.search"), left + 10, y, width - 20, GREEN, 0xFF101014, mouseX, mouseY,
                    () -> client.setScreen(new SpotifySearchScreen(this)));
            y += 18;
            pill(ctx, Text.translatable("spotify.blockphone.library"), left + 10, y, width - 20, 0xFF3A3A48, TEXT, mouseX, mouseY,
                    () -> client.setScreen(new SpotifyLibraryScreen(this)));
            y += 18;
            pill(ctx, Text.translatable("spotify.blockphone.devices"), left + 10, y, width - 20, 0xFF3A3A48, TEXT, mouseX, mouseY,
                    () -> client.setScreen(new SpotifyDevicesScreen(this)));
            return y + 20 - top;
        }

        // The cover, as large as fits with the controls still on screen.
        int room = scrollBottom() - scrollTop() - 104 - (SpotifyPlayer.device() != null ? 0 : -15);
        int size = Math.max(40, Math.min(Math.min(width - 36, 96), room));
        SpotifyArt.draw(ctx, track.largeImage(), left + (width - size) / 2, y, size);
        y += size + 6;

        // Name and artists, with the heart on the right.
        int textW = width - 24;
        line(ctx, track.name(), left + 6, y, textW, TEXT);
        line(ctx, track.artists(), left + 6, y + 10, textW, MUTED);
        Boolean liked = SpotifyPlayer.liked();
        if (liked != null) {
            iconButton(ctx, liked ? SpotifyIcons.HEART : SpotifyIcons.HEART_EMPTY, left + width - 13, y + 5,
                    liked ? GREEN : TEXT, mouseX, mouseY, SpotifyPlayer::toggleLike);
        }
        y += 22;

        // Progress: click to jump.
        int barX = left + 6;
        int barW = width - 12;
        int duration = Math.max(1, track.durationMs());
        int progress = SpotifyPlayer.progressMs();
        int filled = (int) (barW * Math.min(1.0, progress / (double) duration));
        boolean barHover = hovered(barX, y - 3, barW, 8, mouseX, mouseY);
        ctx.fill(barX, y, barX + barW, y + 2, 0xFF4A4A58);
        ctx.fill(barX, y, barX + filled, y + 2, barHover ? GREEN : TEXT);
        if (barHover) {
            ctx.fill(barX + filled - 1, y - 1, barX + filled + 2, y + 3, TEXT);
        }
        hit(barX, y - 3, barW, 8, () -> SpotifyPlayer.seek((int) (duration * Math.max(0, Math.min(1, (clickX - barX) / barW)))));
        y += 5;
        ctx.drawText(textRenderer, SpotifyItems.time(progress), barX, y, MUTED, false);
        String total = SpotifyItems.time(track.durationMs());
        ctx.drawText(textRenderer, total, barX + barW - textRenderer.getWidth(total), y, MUTED, false);
        y += 13;

        // Controls: shuffle, previous, play or pause, next, repeat.
        int mid = left + width / 2;
        int playSize = 15;
        boolean playHover = hovered(mid - playSize / 2, y - 4, playSize, playSize, mouseX, mouseY);
        int px = mid - playSize / 2;
        int py = y - 4;
        int playColor = playHover ? 0xFFFFFFFF : 0xFFE8E8EE;
        ctx.fill(px + 2, py, px + playSize - 2, py + playSize, playColor);
        ctx.fill(px, py + 2, px + playSize, py + playSize - 2, playColor);
        ctx.fill(px + 1, py + 1, px + playSize - 1, py + playSize - 1, playColor);
        SpotifyIcons.draw(ctx, SpotifyPlayer.playing() ? SpotifyIcons.PAUSE : SpotifyIcons.PLAY,
                px + 4 + (SpotifyPlayer.playing() ? 0 : 1), py + 4, 0xFF101014);
        hit(px - 1, py - 1, playSize + 2, playSize + 2, SpotifyPlayer::togglePlay);
        iconButton(ctx, SpotifyIcons.PREVIOUS, mid - 24, y, TEXT, mouseX, mouseY, SpotifyPlayer::previous);
        iconButton(ctx, SpotifyIcons.NEXT, mid + 17, y, TEXT, mouseX, mouseY, SpotifyPlayer::next);
        iconButton(ctx, SpotifyIcons.SHUFFLE, left + 8, y, SpotifyPlayer.shuffle() ? GREEN : MUTED, mouseX, mouseY,
                SpotifyPlayer::toggleShuffle);
        String repeat = SpotifyPlayer.repeat();
        iconButton(ctx, "track".equals(repeat) ? SpotifyIcons.REPEAT_ONE : SpotifyIcons.REPEAT, left + width - 15, y,
                "off".equals(repeat) ? MUTED : GREEN, mouseX, mouseY, SpotifyPlayer::cycleRepeat);
        y += 18;

        // Volume.
        int volume = SpotifyPlayer.volume();
        if (volume >= 0) {
            SpotifyIcons.draw(ctx, SpotifyIcons.SPEAKER, left + 6, y, MUTED);
            int vx = left + 17;
            int vw = width - 23;
            boolean volHover = hovered(vx, y, vw, 7, mouseX, mouseY);
            ctx.fill(vx, y + 2, vx + vw, y + 4, 0xFF4A4A58);
            int vf = vw * volume / 100;
            ctx.fill(vx, y + 2, vx + vf, y + 4, volHover ? GREEN : TEXT);
            hit(vx - 2, y - 1, vw + 4, 9, () -> SpotifyPlayer.setVolume((int) Math.round(100 * Math.max(0, Math.min(1, (clickX - vx) / vw)))));
            y += 12;
        }

        // Where it plays: tap to choose.
        Device device = SpotifyPlayer.device();
        if (device != null) {
            boolean hover = hovered(left + 2, y, width - 4, 13, mouseX, mouseY);
            if (hover) {
                ctx.fill(left + 2, y, left + width - 2, y + 13, 0xFF23232D);
            }
            SpotifyIcons.draw(ctx, SpotifyIcons.device(device.type()), left + 6, y + 3, GREEN);
            line(ctx, Text.translatable("spotify.blockphone.playing_on", device.name()).getString(), left + 17, y + 3, width - 22, GREEN);
            hit(left + 2, y, width - 4, 13, () -> client.setScreen(new SpotifyDevicesScreen(this)));
            y += 15;
        }
        return y - top + 4;
    }
}
