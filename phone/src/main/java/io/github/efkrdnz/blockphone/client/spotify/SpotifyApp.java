package io.github.efkrdnz.blockphone.client.spotify;

import com.mojang.blaze3d.systems.RenderSystem;
import io.github.efkrdnz.blockphone.BlockPhone;
import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.api.PhoneApps;
import io.github.efkrdnz.blockphone.client.api.PhoneTarget;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

/**
 * Registers Spotify: log in with your own Spotify account, then search, browse your playlists
 * and control what plays. Spotify plays on your own devices (the Spotify app on this computer,
 * your phone, a speaker); the phone in the game is the remote.
 */
public final class SpotifyApp {
    private static final Identifier ICON = BlockPhone.id("textures/gui/app/spotify.png");

    /** The transparent waves pick up the dark tile behind the original artwork. */
    public static boolean drawIconIfSpotify(DrawContext ctx, Identifier icon, int x, int y, int size) {
        if (!ICON.equals(icon)) return false;
        ModernUi.round(ctx, x, y, size, size, Math.round(size * 0.23F), 0xFF121212);
        ModernUi.finishLayer(ctx);
        int inset = Math.round(size * 0.10F);
        int diameter = size - 2 * inset;
        RenderSystem.enableBlend();
        ctx.drawTexture(icon, x + inset, y + inset, diameter, diameter, 0, 0, 939, 940, 939, 940);
        return true;
    }

    private SpotifyApp() {
    }

    public static void register(Identifier icon) {
        SpotifyPlayer.init();
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(SpotifyArt::clear));
        PhoneApps.builder(BlockPhone.id("spotify"), Text.translatable("app.blockphone.spotify"), icon)
                .icon(PhoneTarget.forOs(PhoneAppearance.SKY_OS), icon)
                .screen(SpotifyScreen::new)
                .handheld(SpotifyHandheldView::new)
                .settings(SpotifySettingsScreen::new)
                .register();
    }
}
