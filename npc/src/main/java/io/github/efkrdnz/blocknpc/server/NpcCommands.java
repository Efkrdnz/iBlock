package io.github.efkrdnz.blocknpc.server;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import io.github.efkrdnz.blocknpc.NpcEntity;
import io.github.efkrdnz.blocksocial.server.SocialBots;
import io.github.efkrdnz.blocksocial.server.SocialData;
import java.util.regex.Pattern;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.command.CommandSource;
import net.minecraft.command.argument.BlockPosArgumentType;
import net.minecraft.command.argument.EntityArgumentType;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import org.jetbrains.annotations.Nullable;

/**
 * {@code /npc}: everyone controls their own NPCs, and may have them call, text and photograph
 * themselves. Operators control all of them, and may name another player.
 */
public final class NpcCommands {
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]{2,16}");
    private static final SimpleCommandExceptionType BAD_NAME = error("bad_name");
    private static final SimpleCommandExceptionType NAME_TAKEN = error("name_taken");
    private static final SimpleCommandExceptionType TOO_MANY = error("too_many");
    private static final SimpleCommandExceptionType NOT_YOURS = error("not_yours");
    private static final SimpleCommandExceptionType NOT_OTHERS = error("not_others");
    private static final SimpleCommandExceptionType FAR = error("far");
    private static final SimpleCommandExceptionType NO_POST = error("no_post");
    private static final SimpleCommandExceptionType NO_PHOTO = error("no_photo");
    private static final DynamicCommandExceptionType UNKNOWN = new DynamicCommandExceptionType(
            name -> Text.translatable("blocknpc.error.unknown", name));
    private static final DynamicCommandExceptionType PHONE = new DynamicCommandExceptionType(
            key -> Text.translatable("social.blocksocial.error." + key));

    private interface Action {
        void run(CommandContext<ServerCommandSource> ctx, Npc npc) throws CommandSyntaxException;
    }

    private NpcCommands() {
    }

    private static SimpleCommandExceptionType error(String key) {
        return new SimpleCommandExceptionType(Text.translatable("blocknpc.error." + key));
    }

    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> dispatcher.register(CommandManager.literal("npc")
                .then(CommandManager.literal("spawn").then(CommandManager.argument("name", StringArgumentType.word())
                        .executes(NpcCommands::spawn)))
                .then(CommandManager.literal("list").executes(NpcCommands::list))
                .then(simple("remove", (ctx, npc) -> {
                    NpcServer.remove(ctx.getSource().getServer(), npc);
                    tell(ctx, "removed", npc.name());
                }))
                .then(mode("follow", Npc.Mode.FOLLOW))
                .then(mode("stay", Npc.Mode.STAY))
                .then(mode("wander", Npc.Mode.WANDER))
                .then(simple("come", (ctx, npc) -> {
                    npc.bring(ctx.getSource().getPlayerOrThrow());
                    tell(ctx, "come", npc.name());
                }))
                .then(CommandManager.literal("goto").then(npc().then(CommandManager.argument("pos", BlockPosArgumentType.blockPos())
                        .executes(run(NpcCommands::walk)))))
                .then(withPlayer("call", (ctx, npc) -> call(ctx, npc, false)))
                .then(withPlayer("video", (ctx, npc) -> call(ctx, npc, true)))
                .then(simple("hangup", (ctx, npc) -> {
                    SocialBots.hangUp(ctx.getSource().getServer(), npc);
                    tell(ctx, "hangup", npc.name());
                }))
                .then(CommandManager.literal("say").then(npc().then(text().executes(run((ctx, npc) -> {
                    if (!npc.say(ctx.getSource().getServer(), StringArgumentType.getString(ctx, "text"))) {
                        throw FAR.create();
                    }
                })))))
                .then(CommandManager.literal("message").then(npc().then(player().then(text().executes(run((ctx, npc) -> {
                    ServerPlayerEntity to = target(ctx);
                    check(SocialBots.message(ctx.getSource().getServer(), npc, to.getUuid(), StringArgumentType.getString(ctx, "text")));
                    tell(ctx, "message", npc.name(), to.getDisplayName());
                }))))))
                .then(CommandManager.literal("comment").then(npc().executes(run((ctx, npc) -> comment(ctx, npc, null)))
                        .then(text().executes(run((ctx, npc) -> comment(ctx, npc, StringArgumentType.getString(ctx, "text")))))))
                .then(CommandManager.literal("photo").then(npc().executes(run((ctx, npc) -> photo(ctx, npc, "")))
                        .then(player().executes(run((ctx, npc) -> photo(ctx, npc, "")))
                                .then(text().executes(run((ctx, npc) -> photo(ctx, npc, StringArgumentType.getString(ctx, "text"))))))))
                .then(CommandManager.literal("auto").then(npc().then(CommandManager.argument("on", BoolArgumentType.bool())
                        .executes(run((ctx, npc) -> {
                            boolean on = BoolArgumentType.getBool(ctx, "on");
                            npc.setAuto(ctx.getSource().getServer(), on);
                            tell(ctx, on ? "auto_on" : "auto_off", npc.name());
                        })))))));
    }

    // ---- building the command ----

    private static RequiredArgumentBuilder<ServerCommandSource, String> npc() {
        return CommandManager.argument("npc", StringArgumentType.word()).suggests((ctx, builder) -> CommandSource.suggestMatching(
                NpcServer.all().stream().filter(npc -> controls(ctx.getSource(), npc)).map(Npc::name), builder));
    }

    private static RequiredArgumentBuilder<ServerCommandSource, ?> player() {
        return CommandManager.argument("player", EntityArgumentType.player());
    }

    private static RequiredArgumentBuilder<ServerCommandSource, String> text() {
        return CommandManager.argument("text", StringArgumentType.greedyString());
    }

    private static ArgumentBuilder<ServerCommandSource, ?> simple(String name, Action action) {
        return CommandManager.literal(name).then(npc().executes(run(action)));
    }

    private static ArgumentBuilder<ServerCommandSource, ?> withPlayer(String name, Action action) {
        return CommandManager.literal(name).then(npc().executes(run(action)).then(player().executes(run(action))));
    }

    private static ArgumentBuilder<ServerCommandSource, ?> mode(String name, Npc.Mode mode) {
        return simple(name, (ctx, npc) -> {
            npc.setMode(ctx.getSource().getServer(), mode);
            tell(ctx, name, npc.name());
        });
    }

    /** Finds the NPC and checks whose it is first. */
    private static com.mojang.brigadier.Command<ServerCommandSource> run(Action action) {
        return ctx -> {
            String name = StringArgumentType.getString(ctx, "npc");
            Npc npc = NpcServer.named(name);
            if (npc == null) {
                throw UNKNOWN.create(name);
            }
            if (!controls(ctx.getSource(), npc)) {
                throw NOT_YOURS.create();
            }
            action.run(ctx, npc);
            return 1;
        };
    }

    private static boolean controls(ServerCommandSource source, Npc npc) {
        return source.hasPermissionLevel(2) || (source.getPlayer() != null && source.getPlayer().getUuid().equals(npc.owner));
    }

    /** The player named in the command (only operators may name someone else), or whoever typed it. */
    private static ServerPlayerEntity target(CommandContext<ServerCommandSource> ctx) throws CommandSyntaxException {
        boolean named = ctx.getNodes().stream().anyMatch(node -> node.getNode().getName().equals("player"));
        if (!named) {
            return ctx.getSource().getPlayerOrThrow();
        }
        ServerPlayerEntity player = EntityArgumentType.getPlayer(ctx, "player");
        if (player != ctx.getSource().getPlayer() && !ctx.getSource().hasPermissionLevel(2)) {
            throw NOT_OTHERS.create();
        }
        return player;
    }

    private static void tell(CommandContext<ServerCommandSource> ctx, String key, Object... args) {
        ctx.getSource().sendFeedback(() -> Text.translatable("blocknpc.command." + key, args), false);
    }

    private static void check(@Nullable String problem) throws CommandSyntaxException {
        if (problem != null) {
            throw PHONE.create(problem);
        }
    }

    // ---- what they do ----

    private static int spawn(CommandContext<ServerCommandSource> ctx) throws CommandSyntaxException {
        ServerPlayerEntity player = ctx.getSource().getPlayerOrThrow();
        String name = StringArgumentType.getString(ctx, "name");
        if (!NAME.matcher(name).matches()) {
            throw BAD_NAME.create();
        }
        if (NpcServer.named(name) != null || SocialBots.nameTaken(ctx.getSource().getServer(), name, NpcServer.idFor(name))) {
            throw NAME_TAKEN.create();
        }
        if (!ctx.getSource().hasPermissionLevel(2)
                && NpcServer.all().stream().filter(npc -> npc.owner.equals(player.getUuid())).count() >= NpcServer.MAX_PER_PLAYER) {
            throw TOO_MANY.create();
        }
        NpcServer.spawn(player, name);
        tell(ctx, "spawned", name);
        return 1;
    }

    private static int list(CommandContext<ServerCommandSource> ctx) {
        int count = 0;
        for (Npc npc : NpcServer.all()) {
            if (controls(ctx.getSource(), npc)) {
                NpcEntity body = npc.body(ctx.getSource().getServer());
                BlockPos pos = body != null ? body.getBlockPos() : npc.lastPos();
                tell(ctx, "list", npc.name(), Text.translatable("blocknpc.mode." + npc.mode().name().toLowerCase(java.util.Locale.ROOT)),
                        pos.getX(), pos.getY(), pos.getZ());
                count++;
            }
        }
        if (count == 0) {
            tell(ctx, "none");
        }
        return count;
    }

    private static void walk(CommandContext<ServerCommandSource> ctx, Npc npc) throws CommandSyntaxException {
        BlockPos pos = BlockPosArgumentType.getLoadedBlockPos(ctx, "pos");
        NpcEntity body = npc.body(ctx.getSource().getServer());
        if (body == null || body.getWorld() != ctx.getSource().getWorld()) {
            throw FAR.create();
        }
        npc.setMode(ctx.getSource().getServer(), Npc.Mode.STAY); // Or it would turn straight back to its owner.
        if (!body.getNavigation().startMovingTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 1.2)) {
            throw FAR.create();
        }
        tell(ctx, "goto", npc.name(), pos.getX(), pos.getY(), pos.getZ());
    }

    private static void call(CommandContext<ServerCommandSource> ctx, Npc npc, boolean video) throws CommandSyntaxException {
        ServerPlayerEntity player = target(ctx);
        check(npc.call(player, video));
        tell(ctx, "call", npc.name(), player.getDisplayName());
    }

    /** On the newest post of whoever typed it. */
    private static void comment(CommandContext<ServerCommandSource> ctx, Npc npc, @Nullable String text) throws CommandSyntaxException {
        ServerPlayerEntity player = ctx.getSource().getPlayerOrThrow();
        SocialData.Post post = SocialBots.latestPost(ctx.getSource().getServer(), player.getUuid());
        if (post == null) {
            throw NO_POST.create();
        }
        check(SocialBots.comment(ctx.getSource().getServer(), npc, post.id, text != null ? text : NpcWords.comment()));
        tell(ctx, "comment", npc.name());
    }

    private static void photo(CommandContext<ServerCommandSource> ctx, Npc npc, String caption) throws CommandSyntaxException {
        ServerPlayerEntity player = target(ctx);
        ServerCommandSource source = ctx.getSource();
        if (!npc.photo.start(player, caption, result -> source.sendFeedback(() -> result, false))) {
            throw NO_PHOTO.create();
        }
        tell(ctx, "photo", npc.name());
    }
}
