package io.github.efkrdnz.blocknpc.server;

import com.google.gson.JsonObject;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.efkrdnz.blocknpc.NpcEntity;
import io.github.efkrdnz.blocksocial.server.SocialBots;
import io.github.efkrdnz.blocksocial.server.SocialData;
import io.github.efkrdnz.blocksocial.voice.VoiceFormat;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.UUID;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;

/**
 * Runs on a real server: ./gradlew :npc:runGametest. Calls ringing and the photo itself need a
 * real game, so those are in the demo (:npc:runDemo).
 */
public class NpcGameTest implements FabricGameTest {
    private static ServerPlayerEntity player(TestContext ctx) {
        ServerPlayerEntity player = ctx.createMockCreativeServerPlayerInWorld();
        BlockPos at = ctx.getAbsolutePos(new BlockPos(4, 2, 4));
        player.refreshPositionAndAngles(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
        SocialData.get(player.getServer()).names.put(player.getUuid(), player.getGameProfile().getName());
        return player;
    }

    /** Runs as someone who is not an operator; null when it worked, else the error's key. */
    private static String run(ServerPlayerEntity player, String command) {
        return run(player, command, 0);
    }

    private static String run(ServerPlayerEntity player, String command, int level) {
        try {
            MinecraftServer server = player.getServer();
            server.getCommandManager().getDispatcher().execute(command, player.getCommandSource().withLevel(level));
            return null;
        } catch (CommandSyntaxException e) {
            return e.getRawMessage() instanceof net.minecraft.text.Text text
                    && text.getContent() instanceof net.minecraft.text.TranslatableTextContent key ? key.getKey() : e.getMessage();
        }
    }

    private static void same(Object expected, Object actual) {
        if (!java.util.Objects.equals(expected, actual)) {
            throw new net.minecraft.test.GameTestException("Expected " + expected + " but got " + actual);
        }
    }

    private static byte[] png() {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(new BufferedImage(32, 48, BufferedImage.TYPE_INT_RGB), "png", out);
            return out.toByteArray();
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static Npc spawn(ServerPlayerEntity player, String name) {
        Npc old = NpcServer.named(name); // Saved by a run that failed halfway.
        if (old != null) {
            NpcServer.remove(player.getServer(), old);
        }
        same(null, run(player, "npc spawn " + name));
        return NpcServer.named(name);
    }

    private static void clean(ServerPlayerEntity player, Npc... npcs) {
        for (Npc npc : npcs) {
            NpcServer.remove(player.getServer(), npc);
        }
        player.getServer().getPlayerManager().remove(player);
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void understandsWhatIsAsked(TestContext ctx) {
        ServerPlayerEntity player = player(ctx);
        ServerPlayerEntity stranger = player(ctx);
        Npc npc = spawn(player, "Words");
        Object[][] cases = {
                {"Beni ARA!", NpcWords.Action.CALL}, {"call me please", NpcWords.Action.CALL},
                {"görüntülü arar mısın", NpcWords.Action.VIDEO}, {"fotoğrafımı çek", NpcWords.Action.PHOTO},
                {"take a photo of me", NpcWords.Action.PHOTO}, {"beni takip et", NpcWords.Action.FOLLOW},
                {"GEL buraya", NpcWords.Action.COME}, {"burada kal", NpcWords.Action.STAY},
                {"selam", NpcWords.Action.NONE}, {"nice photo!", NpcWords.Action.NONE},
                {"don't call me", NpcWords.Action.NONE}, {"beni arama", NpcWords.Action.NONE},
                {"fotoğraf çekme", NpcWords.Action.NONE}, {"GÜZEL FOTOĞRAF", NpcWords.Action.NONE},
                {"araba aldım", NpcWords.Action.NONE}, {"", NpcWords.Action.NONE}};
        for (Object[] c : cases) {
            NpcWords.Reply reply = NpcWords.reply(npc, player, (String) c[0], false);
            ctx.assertTrue(reply.action() == c[1] && !reply.text().isBlank(), c[0] + " gave " + reply);
        }
        same(NpcWords.Action.NONE, NpcWords.reply(npc, stranger, "follow me", false).action());
        ctx.assertTrue(NpcWords.reply(npc, player, "neredesin", false).text().contains("next to you"), "Should say it is here");
        clean(player, npc);
        player.getServer().getPlayerManager().remove(stranger);
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 400)
    public void answersTextsAndComments(TestContext ctx) {
        ServerPlayerEntity player = player(ctx);
        MinecraftServer server = player.getServer();
        SocialData data = SocialData.get(server);
        Npc npc = spawn(player, "Chatty");
        NpcEntity body = npc.body(server);
        ctx.assertTrue(body != null && body.distanceTo(player) < 6, "Should stand near its owner: " + body);
        SocialBots.Bot asPlayer = new SocialBots.Bot() {
            @Override
            public UUID id() {
                return player.getUuid();
            }

            @Override
            public String name() {
                return player.getGameProfile().getName();
            }
        };
        same("blocknpc.error.no_post", run(player, "npc comment Chatty"));
        same(null, SocialBots.post(server, asPlayer, png(), "My house", new JsonObject()));
        SocialData.Post post = SocialBots.latestPost(server, player.getUuid());
        npc.onPost(player, post);
        npc.onMessage(player, "selam");
        same(null, run(player, "npc message Chatty @s Hello there", 2));
        ctx.waitAndRun(260, () -> {
            ctx.assertTrue(post.likes.contains(npc.id()), "Should like the post");
            same(1, post.comments.size());
            same(npc.id(), post.comments.get(0).author());
            same(null, run(player, "npc comment Chatty Wow!"));
            same("Wow!", post.comments.get(1).text());
            long texts = data.conversation(player.getUuid(), npc.id(), true).stream().filter(m -> m.from().equals(npc.id())).count();
            same(2L, texts);
            // Without BlockNPC on the other side, these say so instead of hanging.
            same("blocknpc.error.no_photo", run(player, "npc photo Chatty"));
            ctx.assertTrue(run(player, "npc call Chatty") != null, "A call without a phone can't work");
            clean(player, npc);
            ctx.complete();
        });
    }

    /** Polls: test servers run ahead of the threads that load chunks. */
    private static void when(TestContext ctx, java.util.function.BooleanSupplier ready, Runnable then) {
        ctx.waitAndRun(5, () -> {
            if (ready.getAsBoolean()) {
                then.run();
            } else {
                when(ctx, ready, then);
            }
        });
    }

    /** With the chunks round the new place loading, which takes a game that answers otherwise. */
    private static void teleport(ServerPlayerEntity player, int dz) {
        player.requestTeleport(player.getX(), player.getY(), player.getZ() + dz);
        player.getServerWorld().getChunkManager().updatePosition(player);
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 20000)
    public void followsAndCatchesUp(TestContext ctx) {
        ServerPlayerEntity player = player(ctx);
        MinecraftServer server = player.getServer();
        Npc npc = spawn(player, "Shadow");
        java.util.function.BooleanSupplier beside = () -> {
            player.networkHandler.chunkDataSender.onAcknowledgeChunks(64); // As a game does.
            NpcEntity body = npc.body(server);
            return body != null && body.distanceTo(player) < 8;
        };
        teleport(player, 400);
        when(ctx, beside, () -> {
            same(npc.id(), npc.body(server).npcId());
            same(null, run(player, "npc stay Shadow"));
            teleport(player, -400);
            ctx.waitAndRun(100, () -> {
                ctx.assertFalse(beside.getAsBoolean(), "Should have stayed");
                same(null, run(player, "npc come Shadow"));
                when(ctx, beside, () -> {
                    clean(player, npc);
                    ctx.complete();
                });
            });
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void onlyItsOwnerControlsIt(TestContext ctx) {
        ServerPlayerEntity player = player(ctx);
        ServerPlayerEntity stranger = player(ctx);
        Npc npc = spawn(player, "Mine");
        for (String command : new String[]{"remove Mine", "stay Mine", "call Mine", "photo Mine", "say Mine hi", "auto Mine false"}) {
            same("blocknpc.error.not_yours", run(stranger, "npc " + command));
        }
        same("blocknpc.error.name_taken", run(stranger, "npc spawn mine"));
        same("blocknpc.error.bad_name", run(stranger, "npc spawn x"));
        same("blocknpc.error.unknown", run(stranger, "npc stay Nobody"));
        Npc two = spawn(player, "Mine2");
        Npc three = spawn(player, "Mine3");
        same("blocknpc.error.too_many", run(player, "npc spawn Mine4"));
        clean(player, npc, two, three);
        player.getServer().getPlayerManager().remove(stranger);
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void isSavedAndDies(TestContext ctx) {
        ServerPlayerEntity player = player(ctx);
        MinecraftServer server = player.getServer();
        Npc npc = spawn(player, "Mortal");
        same(null, run(player, "npc wander Mortal"));
        same(null, run(player, "npc auto Mortal false"));
        Npc read = Npc.read(npc.write());
        same(npc.id(), read.id());
        same("Mortal", read.name());
        same(player.getUuid(), read.owner);
        same(Npc.Mode.WANDER, read.mode());
        same(false, read.auto());
        same(npc.lastPos(), read.lastPos());

        NpcEntity body = npc.body(server);
        DamageSource lava = body.getDamageSources().lava();
        ctx.assertFalse(body.damage(lava, 100), "Lava should not hurt it");
        body.kill();
        ctx.waitAndRun(40, () -> {
            same(null, NpcServer.named("Mortal"));
            player.getServer().getPlayerManager().remove(player);
            ctx.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void babbleIsValidVoice(TestContext ctx) {
        // Frames the phone can play; the encoder refuses anything but whole ones.
        new NpcVoice(UUID.randomUUID()).speak("Alo! Nasılsın? Çok uzun bir cümle: " + "abc ".repeat(200));
        ctx.assertTrue(VoiceFormat.FRAME > 0, "No voice");
        ctx.complete();
    }
}
