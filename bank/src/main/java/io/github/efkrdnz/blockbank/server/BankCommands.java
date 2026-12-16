package io.github.efkrdnz.blockbank.server;

import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.Collection;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.command.argument.EntityArgumentType;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;

/**
 * {@code /bank balance} for everyone; {@code /bank balance <player>}, {@code add}, {@code take}
 * and {@code set} for operators, to run an economy or to test.
 */
public final class BankCommands {
    private BankCommands() {
    }

    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> dispatcher.register(
                CommandManager.literal("bank")
                        .then(CommandManager.literal("balance")
                                .executes(ctx -> showBalance(ctx.getSource(), ctx.getSource().getPlayerOrThrow()))
                                .then(CommandManager.argument("player", EntityArgumentType.player())
                                        .requires(source -> source.hasPermissionLevel(2))
                                        .executes(ctx -> showBalance(ctx.getSource(), EntityArgumentType.getPlayer(ctx, "player")))))
                        .then(adminCommand("add"))
                        .then(adminCommand("take"))
                        .then(adminCommand("set"))));
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<ServerCommandSource> adminCommand(String name) {
        return CommandManager.literal(name)
                .requires(source -> source.hasPermissionLevel(2))
                .then(CommandManager.argument("players", EntityArgumentType.players())
                        .then(CommandManager.argument("amount", LongArgumentType.longArg(0, BankServer.MAX_AMOUNT * 1000))
                                .executes(ctx -> adjust(ctx, name))));
    }

    private static int showBalance(ServerCommandSource source, ServerPlayerEntity player) {
        long balance = BankData.get(source.getServer()).balance(player.getUuid());
        source.sendFeedback(() -> Text.translatable("command.blockbank.balance", player.getDisplayName(), balance), false);
        return (int) Math.min(Integer.MAX_VALUE, balance);
    }

    private static int adjust(CommandContext<ServerCommandSource> ctx, String op) throws CommandSyntaxException {
        Collection<ServerPlayerEntity> players = EntityArgumentType.getPlayers(ctx, "players");
        long amount = LongArgumentType.getLong(ctx, "amount");
        ServerCommandSource source = ctx.getSource();
        BankData data = BankData.get(source.getServer());
        for (ServerPlayerEntity player : players) {
            long balance = data.balance(player.getUuid());
            long delta = switch (op) {
                case "add" -> amount;
                case "take" -> -Math.min(amount, balance);
                default -> amount - balance;
            };
            if (delta != 0) {
                BankServer.change(source.getServer(), player.getUuid(), delta, "admin", "", "");
            }
            long after = data.balance(player.getUuid());
            source.sendFeedback(() -> Text.translatable("command.blockbank.balance", player.getDisplayName(), after), true);
        }
        return players.size();
    }
}
