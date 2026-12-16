package io.github.efkrdnz.blockphone.client.spotify;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/** Spotify's page in Settings: the account, logging out, and the Client ID. */
public class SpotifySettingsScreen extends SpotifyBaseScreen {
    public SpotifySettingsScreen(Screen parent) {
        super(Text.translatable("spotify.blockphone.settings"), parent);
    }

    @Override
    protected boolean miniPlayer() {
        return false;
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        int y = top + 2;
        y += drawHeading(ctx, Text.translatable("spotify.blockphone.account"), left + 4, y);
        ctx.fill(left + 2, y, left + width - 2, y + 22, CARD);
        if (SpotifyAccount.loggedIn()) {
            line(ctx, SpotifyAccount.displayName(), left + 6, y + 3, width - 12, TEXT);
            String plan = SpotifyAccount.premium() ? "Premium" : SpotifyAccount.product().isEmpty() ? "?" : "Free";
            line(ctx, Text.translatable("spotify.blockphone.plan", plan).getString(), left + 6, y + 12, width - 12, MUTED);
        } else {
            line(ctx, Text.translatable("spotify.blockphone.not_logged_in").getString(), left + 6, y + 7, width - 12, MUTED);
        }
        y += 25;
        if (SpotifyAccount.loggedIn()) {
            pill(ctx, Text.translatable("spotify.blockphone.log_out"), left + 4, y, width - 8, 0xFF6A2A30, TEXT, mouseX, mouseY,
                    SpotifyAccount::logOut);
            y += 17;
            if (!SpotifyAccount.premium()) {
                y += drawWrapped(ctx, Text.translatable("spotify.blockphone.premium_note"), left + 6, y + 2, width - 12, MUTED) + 6;
            }
        }
        y += 4;
        y += drawHeading(ctx, Text.translatable("spotify.blockphone.connection"), left + 4, y);
        String id = SpotifyAccount.clientId();
        ctx.fill(left + 2, y, left + width - 2, y + 13, CARD);
        line(ctx, id.isEmpty() ? Text.translatable("spotify.blockphone.no_client_id").getString()
                : Text.translatable("spotify.blockphone.client_id").getString() + ": " + id.substring(0, Math.min(8, id.length())) + "...",
                left + 6, y + 3, width - 12, id.isEmpty() ? MUTED : TEXT);
        y += 16;
        pill(ctx, Text.translatable("spotify.blockphone.setup"), left + 4, y, width - 8, 0xFF3A3A48, TEXT, mouseX, mouseY,
                () -> client.setScreen(new SpotifySetupScreen(this)));
        y += 18;
        y += drawWrapped(ctx, Text.translatable("spotify.blockphone.privacy"), left + 6, y + 2, width - 12, MUTED) + 6;
        return y - top;
    }
}
