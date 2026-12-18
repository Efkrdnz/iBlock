package io.github.efkrdnz.blockphone.client.games;

import com.mojang.brigadier.arguments.StringArgumentType;
import io.github.efkrdnz.blockphone.BlockPhone;
import io.github.efkrdnz.blockphone.client.api.PhoneApps;
import io.github.efkrdnz.blockphone.client.app.HomeLayout;
import io.github.efkrdnz.blockphone.client.handheld.HandheldPhone;
import io.github.efkrdnz.blockphone.client.screen.PhoneHomeScreen;
import io.github.efkrdnz.blockphone.item.PhoneItems;
import java.util.Locale;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.text.Text;

/** Chat closes after running the command. Open the preview on the next tick. */
public final class ChessInvite {
    private static String pending;

    private ChessInvite() {}

    public static void register() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registry) ->
                dispatcher.register(ClientCommandManager.literal("phonechess")
                        .then(ClientCommandManager.argument("code", StringArgumentType.word()).executes(context -> {
                            String code = StringArgumentType.getString(context, "code").toUpperCase(Locale.ROOT);
                            if (!code.matches("[A-Z0-9]{8}")) {
                                context.getSource().sendError(Text.literal("Invalid chess code."));
                                return 0;
                            }
                            pending = code;
                            return 1;
                        }))));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> pending = null);
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (pending == null) return;
            String code = pending;
            pending = null;
            if (client.player == null) return;
            var chess = PhoneApps.get(BlockPhone.id("chess"));
            if (client.player.getInventory().count(PhoneItems.PHONE) == 0) {
                client.player.sendMessage(Text.literal("You need a phone to play chess."), false);
            } else if (ChessGame.playingOffline()) {
                client.player.sendMessage(Text.literal("Finish your bot game, then click the invitation again."), false);
            } else if (!HomeLayout.canLaunch(chess)) {
                client.player.sendMessage(Text.literal("Install Chess from the phone Store first."), false);
            } else if (HandheldPhone.launch(chess, new PhoneHomeScreen()) instanceof ChessGame game) {
                game.preview(code);
                client.setScreen(game);
            }
        });
    }
}
