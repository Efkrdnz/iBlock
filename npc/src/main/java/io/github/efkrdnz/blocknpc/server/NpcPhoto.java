package io.github.efkrdnz.blocknpc.server;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.github.efkrdnz.blocknpc.NpcEntity;
import io.github.efkrdnz.blocknpc.net.NpcPayloads;
import io.github.efkrdnz.blocksocial.server.SocialBots;
import io.github.efkrdnz.blocksocial.server.TextRules;
import java.time.OffsetDateTime;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.SharedConstants;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.jetbrains.annotations.Nullable;

/**
 * Taking a photo of a player for Blockgram: the NPC comes over, stands in front of them, holds its
 * phone up and posts the picture with where it was taken.
 */
final class NpcPhoto {
    private enum Step {
        IDLE, COMING, WALKING, AIMING, WAITING
    }

    private static final double NEAR = 14;
    private static final int COMING_TICKS = 260;
    private static final int WALKING_TICKS = 70;
    private static final int AIMING_TICKS = 30;
    private static final int WAITING_TICKS = 300;
    private static int nextToken = 1;

    private final Npc npc;
    private Step step = Step.IDLE;
    private int ticks;
    private int tries;
    private UUID target;
    private String caption = "";
    /** Told how it went; null when nobody is waiting to hear. */
    @Nullable
    private Consumer<Text> report;
    @Nullable
    private Vec3d spot;
    private int token;
    /** Where the player stood and what it was like when the picture was taken. */
    private JsonObject details = new JsonObject();

    NpcPhoto(Npc npc) {
        this.npc = npc;
    }

    boolean active() {
        return step != Step.IDLE;
    }

    boolean aiming() {
        return step == Step.AIMING || step == Step.WAITING;
    }

    @Nullable
    ServerPlayerEntity target(MinecraftServer server) {
        return active() ? server.getPlayerManager().getPlayer(target) : null;
    }

    /** False if it is already taking one, or this player's game can't. */
    boolean start(ServerPlayerEntity player, String caption, @Nullable Consumer<Text> report) {
        if (active() || !ServerPlayNetworking.canSend(player, NpcPayloads.TakePhoto.ID)) {
            return false;
        }
        this.target = player.getUuid();
        this.caption = caption;
        this.report = report;
        this.tries = 0;
        go(Step.COMING);
        return true;
    }

    private void go(Step next) {
        step = next;
        ticks = 0;
    }

    private void finish(Text result) {
        step = Step.IDLE;
        if (report != null) {
            report.accept(result);
            report = null;
        }
    }

    private void fail(String reason) {
        finish(Text.translatable("blocknpc.photo.failed." + reason, npc.name()));
    }

    void tick(MinecraftServer server, @Nullable NpcEntity body) {
        if (!active()) {
            return;
        }
        ServerPlayerEntity player = target(server);
        if (player == null) {
            fail("gone");
            return;
        }
        ticks++;
        boolean here = body != null && body.getWorld() == player.getWorld() && body.distanceTo(player) < NEAR;
        switch (step) {
            case COMING -> {
                if (here) {
                    spot = NpcSpots.inFront(player);
                    if (spot == null) {
                        spot = body.getPos();
                    }
                    body.getNavigation().startMovingTo(spot.x, spot.y, spot.z, 1.3);
                    go(Step.WALKING);
                } else if (ticks % 100 == 1) {
                    npc.bring(player);
                } else if (ticks > COMING_TICKS) {
                    fail("far");
                }
            }
            case WALKING -> {
                if (!here) {
                    go(Step.COMING);
                } else if (body.getPos().squaredDistanceTo(spot) < 1) {
                    body.getNavigation().stop();
                    go(Step.AIMING);
                } else if (ticks > WALKING_TICKS) {
                    npc.teleport(body, player.getServerWorld(), spot, player.getPos()); // Something is in the way.
                    go(Step.AIMING);
                }
            }
            case AIMING -> {
                if (ticks < AIMING_TICKS) {
                    return;
                }
                if (!here || !body.canSee(player)) {
                    // They walked off: after them, a few times.
                    if (++tries > 3) {
                        fail("far");
                    } else {
                        go(Step.COMING);
                    }
                    return;
                }
                token = nextToken++;
                details = details(player, body);
                ServerPlayNetworking.send(player, new NpcPayloads.TakePhoto(token, body.getId()));
                body.getWorld().playSound(null, body.getBlockPos(), SoundEvents.ITEM_SPYGLASS_USE, SoundCategory.NEUTRAL, 1.0F, 1.4F);
                go(Step.WAITING);
            }
            case WAITING -> {
                if (ticks > WAITING_TICKS) {
                    fail("picture");
                }
            }
            case IDLE -> {
            }
        }
    }

    /** The picture came back from {@code player}'s game. False if it is not the one asked for. */
    boolean taken(ServerPlayerEntity player, NpcPayloads.PhotoTaken taken) {
        if (step != Step.WAITING || taken.token() != token || !player.getUuid().equals(target)) {
            return false;
        }
        byte[] png = taken.upload() < 0 ? null : SocialBots.takeUpload(player, taken.upload());
        if (png == null) {
            fail("picture");
            return true;
        }
        String where = "X: " + details.get("x").getAsInt() + " Y: " + details.get("y").getAsInt() + " Z: " + details.get("z").getAsInt();
        String words = caption.isBlank() ? NpcWords.caption(player) : caption;
        // The place always fits: a long caption is cut instead.
        words = TextRules.clean(words, TextRules.CAPTION - where.length() - 3);
        String problem = SocialBots.post(player.getServer(), npc, png, words + " | " + where, details);
        finish(problem == null ? Text.translatable("blocknpc.photo.posted", npc.name(), where)
                : Text.translatable("social.blocksocial.error." + problem));
        return true;
    }

    /** What the phone records about a photo (PhotoMetadata), with the player's own coordinates. */
    private JsonObject details(ServerPlayerEntity player, NpcEntity body) {
        ServerWorld world = player.getServerWorld();
        BlockPos pos = player.getBlockPos();
        JsonObject json = new JsonObject();
        json.addProperty("taken", OffsetDateTime.now().toString());
        json.addProperty("photographer", npc.name());
        json.addProperty("x", pos.getX());
        json.addProperty("y", pos.getY());
        json.addProperty("z", pos.getZ());
        json.addProperty("yaw", Math.round(MathHelper.wrapDegrees(body.getHeadYaw()) * 10) / 10.0);
        json.addProperty("dimension", world.getRegistryKey().getValue().toString());
        world.getBiome(pos).getKey().ifPresent(key -> json.addProperty("biome", key.getValue().toString()));
        json.addProperty("day", world.getTimeOfDay() / 24000L + 1);
        json.addProperty("timeOfDay", Math.floorMod(world.getTimeOfDay(), 24000L));
        json.addProperty("weather", world.isThundering() ? "thunder" : world.isRaining() ? "rain" : "clear");
        json.addProperty("gameVersion", SharedConstants.getGameVersion().getName());
        JsonArray players = new JsonArray();
        players.add(player.getGameProfile().getName());
        json.add("players", players);
        return json;
    }
}
