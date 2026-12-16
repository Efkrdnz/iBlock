package io.github.efkrdnz.blockphone.client.spotify;

import io.github.efkrdnz.blockphone.client.api.HandheldView;
import io.github.efkrdnz.blockphone.client.api.PhoneNav;
import io.github.efkrdnz.blockphone.client.handheld.HandCursor;
import io.github.efkrdnz.blockphone.client.spotify.SpotifyItems.Device;
import io.github.efkrdnz.blockphone.client.spotify.SpotifyItems.Track;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import org.jetbrains.annotations.Nullable;

/**
 * Spotify on the phone in hand: what is playing, while you walk. Enter plays or pauses, Left
 * and Right skip, Up and Down change the volume.
 */
public class SpotifyHandheldView implements HandheldView {
    private static final int TEXT = 0xFFFFFFFF;
    private static final int MUTED = 0xFF9090A0;
    private int volumeShown;

    @Override
    public void tick() {
        if (SpotifyAccount.loggedIn()) {
            SpotifyPlayer.watch();
        }
        volumeShown = Math.max(0, volumeShown - 1);
    }

    @Override
    public boolean onPointerClick(double x, double y, int width, int height) {
        int controlsY = 17 + Math.min(width - 30, 56) + 5 + 23 + 12;
        if (SpotifyPlayer.track() == null || y < controlsY - 4 || y >= controlsY + 11) return false;
        double dx = x - width / 2;
        if (dx >= -26 && dx < -11) return onNavigate(PhoneNav.LEFT);
        if (dx >= 11 && dx < 26) return onNavigate(PhoneNav.RIGHT);
        return dx >= -7 && dx < 8 && onNavigate(PhoneNav.SELECT);
    }

    @Override
    public boolean onNavigate(PhoneNav nav) {
        if (!SpotifyAccount.loggedIn()) {
            return false;
        }
        switch (nav) {
            case SELECT -> SpotifyPlayer.togglePlay();
            case LEFT -> SpotifyPlayer.previous();
            case RIGHT -> SpotifyPlayer.next();
            case UP -> {
                SpotifyPlayer.changeVolume(10);
                volumeShown = 30;
            }
            case DOWN -> {
                SpotifyPlayer.changeVolume(-10);
                volumeShown = 30;
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    @Override
    public @Nullable Screen openFullScreen(Screen home) {
        return new SpotifyScreen(home);
    }

    @Override
    public void render(DrawContext ctx, int width, int height) {
        TextRenderer font = MinecraftClient.getInstance().textRenderer;
        ctx.fill(0, 0, width, 12, SpotifyBaseScreen.ACCENT);
        ctx.drawText(font, Text.translatable("app.blockphone.spotify"), 3, 2, TEXT, true);
        Track track = SpotifyPlayer.track();
        if (!SpotifyAccount.loggedIn() || track == null) {
            String key = !SpotifyAccount.loggedIn() ? "spotify.blockphone.hand.log_in"
                    : SpotifyPlayer.known() ? "spotify.blockphone.hand.nothing" : "spotify.blockphone.loading";
            int y = 40;
            for (OrderedText line : font.wrapLines(Text.translatable(key), width - 8)) {
                ctx.drawText(font, line, (width - font.getWidth(line)) / 2, y, MUTED, false);
                y += 10;
            }
            return;
        }
        int size = Math.min(width - 30, 56);
        int x = (width - size) / 2;
        int y = 17;
        SpotifyArt.draw(ctx, track.largeImage(), x, y, size);
        y += size + 5;
        fit(ctx, font, track.name(), y, width, TEXT);
        fit(ctx, font, track.artists(), y + 10, width, MUTED);
        y += 23;

        int barW = width - 12;
        int duration = Math.max(1, track.durationMs());
        int progress = SpotifyPlayer.progressMs();
        ctx.fill(6, y, 6 + barW, y + 2, 0xFF4A4A58);
        ctx.fill(6, y, 6 + (int) (barW * Math.min(1.0, progress / (double) duration)), y + 2, SpotifyIcons.GREEN);
        y += 12;

        int mid = width / 2;
        if (HandCursor.over(mid - 26, y - 4, 15, 15)) ctx.fill(mid - 26, y - 4, mid - 11, y + 11, 0x30FFFFFF);
        if (HandCursor.over(mid + 11, y - 4, 15, 15)) ctx.fill(mid + 11, y - 4, mid + 26, y + 11, 0x30FFFFFF);
        SpotifyIcons.draw(ctx, SpotifyIcons.PREVIOUS, mid - 22, y, TEXT);
        SpotifyIcons.draw(ctx, SpotifyIcons.NEXT, mid + 15, y, TEXT);
        ctx.fill(mid - 7, y - 4, mid + 8, y + 11, HandCursor.over(mid - 7, y - 4, 15, 15) ? SpotifyIcons.GREEN : TEXT);
        SpotifyIcons.draw(ctx, SpotifyPlayer.playing() ? SpotifyIcons.PAUSE : SpotifyIcons.PLAY,
                mid - 3 + (SpotifyPlayer.playing() ? 0 : 1), y, 0xFF101014);
        y += 18;

        Text message = SpotifyPlayer.message();
        int volume = SpotifyPlayer.volume();
        if (message != null) {
            for (OrderedText line : font.wrapLines(message, width - 8)) {
                ctx.drawText(font, line, (width - font.getWidth(line)) / 2, y, 0xFFFF9090, false);
                y += 9;
            }
        } else if (volumeShown > 0 && volume >= 0) {
            SpotifyIcons.draw(ctx, SpotifyIcons.SPEAKER, 6, y, MUTED);
            ctx.fill(17, y + 2, width - 6, y + 4, 0xFF4A4A58);
            ctx.fill(17, y + 2, 17 + (width - 23) * volume / 100, y + 4, TEXT);
        } else {
            Device device = SpotifyPlayer.device();
            if (device != null) {
                fit(ctx, font, device.name(), y, width, SpotifyIcons.GREEN);
            }
        }
    }

    private static void fit(DrawContext ctx, TextRenderer font, String text, int y, int width, int color) {
        String shown = font.getWidth(text) > width - 6 ? font.trimToWidth(text, width - 12) + "..." : text;
        ctx.drawText(font, shown, (width - font.getWidth(shown)) / 2, y, color, false);
    }
}
