package io.github.efkrdnz.blocksocial.client.ui;

import java.util.UUID;
import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.PlayerSkinDrawer;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.util.DefaultSkinHelper;
import net.minecraft.client.util.SkinTextures;

/** Draws a player's face from their skin: the real one if they are online, else the default for their id. */
public final class PlayerFaces {
    private PlayerFaces() {
    }

    public static void draw(DrawContext ctx, String playerId, int x, int y, int size) {
        draw(ctx, playerId, x, y, size, ModernUi.colors().bg());
    }

    public static void draw(DrawContext ctx, String playerId, int x, int y, int size, int background) {
        UUID id;
        try {
            id = UUID.fromString(playerId);
        } catch (IllegalArgumentException e) {
            return;
        }
        SkinTextures skin = null;
        var handler = MinecraftClient.getInstance().getNetworkHandler();
        if (handler != null) {
            PlayerListEntry entry = handler.getPlayerListEntry(id);
            if (entry != null) {
                skin = entry.getSkinTextures();
            }
        }
        if (skin == null) {
            skin = DefaultSkinHelper.getSkinTextures(id);
        }
        boolean sky = PhoneAppearance.modern();
        if (sky) {
            ModernUi.finishLayer(ctx);
        } else {
            ctx.fill(x - 1, y - 1, x + size + 1, y + size + 1, 0xFF0B0B10);
        }
        PlayerSkinDrawer.draw(ctx, skin, x, y, size);
        if (sky) {
            SocialStyle.corners(ctx, x, y, size, size, size / 2, background);
        }
    }
}
