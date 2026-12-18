package io.github.efkrdnz.blocknpc.server;

import io.github.efkrdnz.blocknpc.BlockNpc;
import io.github.efkrdnz.blocknpc.NpcEntity;
import io.github.efkrdnz.blocksocial.server.SocialBots;
import io.github.efkrdnz.blocksocial.server.SocialData;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

/**
 * One NPC: who it is on the phone, and what it is doing. Its body ({@link NpcEntity}) may be
 * missing while its chunk is not loaded.
 */
public final class Npc implements SocialBots.Bot {
    public enum Mode {
        /** Walks after its owner, and catches up with them wherever they go. */
        FOLLOW,
        STAY,
        WANDER
    }

    private static final double FOLLOW_FROM = 4.5;
    private static final double FOLLOW_TO = 3.0;
    /** Further than this from its owner, a following NPC catches up at once, as a tamed wolf does. */
    private static final double CATCH_UP = 20.0;
    private static final int BRING_TICKS = 200;
    private static final int RING_TICKS = 50;

    private final UUID id;
    private final String name;
    final UUID owner;
    private Mode mode = Mode.FOLLOW;
    /** Answers texts and comments on posts by itself. */
    private boolean auto = true;
    private RegistryKey<World> lastWorld = World.OVERWORLD;
    private BlockPos lastPos = BlockPos.ORIGIN;
    /** The entity that is its body now. Any older one that turns up in a chunk is not it, and goes. */
    private UUID bodyId = new UUID(0, 0);

    // Not saved.
    @Nullable
    private UUID bringTo;
    private int bringTicks;
    private boolean video;
    /** Ticks left looking at the phone, typing. */
    private int texting;
    private final NpcVoice voice;
    final NpcPhoto photo = new NpcPhoto(this);

    Npc(UUID id, String name, UUID owner) {
        this.id = id;
        this.name = name;
        this.owner = owner;
        this.voice = new NpcVoice(id);
    }

    // ---- who ----

    @Override
    public UUID id() {
        return id;
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public int entityId(MinecraftServer server) {
        NpcEntity body = body(server);
        return body == null ? -1 : body.getId();
    }

    @Nullable
    public NpcEntity body(MinecraftServer server) {
        for (ServerWorld world : server.getWorlds()) {
            if (world.getEntity(bodyId) instanceof NpcEntity body && !body.isRemoved()) {
                return body;
            }
        }
        return null;
    }

    public boolean isBody(UUID entity) {
        return bodyId.equals(entity);
    }

    public Mode mode() {
        return mode;
    }

    public boolean auto() {
        return auto;
    }

    void setAuto(MinecraftServer server, boolean auto) {
        this.auto = auto;
        NpcData.get(server).markDirty();
    }

    void setMode(MinecraftServer server, Mode mode) {
        this.mode = mode;
        NpcEntity body = body(server);
        if (body != null) {
            body.getNavigation().stop();
        }
        NpcData.get(server).markDirty();
    }

    /** Whether it may stroll about now. */
    public boolean wandering() {
        return mode == Mode.WANDER && !photo.active() && !SocialBots.inCall(this) && bringTo == null;
    }

    RegistryKey<World> lastWorld() {
        return lastWorld;
    }

    BlockPos lastPos() {
        return lastPos;
    }

    // ---- moving ----

    /** Brings its body to {@code player}, loading where it is first if needed. */
    void bring(ServerPlayerEntity player) {
        if (!player.getUuid().equals(bringTo)) {
            bringTo = player.getUuid();
            bringTicks = 0;
        }
    }

    /** Puts a body for this NPC near {@code player}. */
    void spawnBody(ServerPlayerEntity player) {
        ServerWorld world = player.getServerWorld();
        Vec3d at = NpcSpots.near(player);
        NpcEntity body = new NpcEntity(BlockNpc.NPC, world);
        body.setNpc(id);
        bodyId = body.getUuid();
        body.setCustomName(Text.literal(name));
        Vec3d pos = at != null ? at : player.getPos();
        float yaw = NpcSpots.yaw(pos, player.getPos());
        body.refreshPositionAndAngles(pos.x, pos.y, pos.z, yaw, 0);
        body.setHeadYaw(yaw);
        body.setBodyYaw(yaw);
        world.spawnEntity(body);
        remember(body);
    }

    private void remember(NpcEntity body) {
        lastWorld = body.getWorld().getRegistryKey();
        lastPos = body.getBlockPos();
    }

    private void tickBring(MinecraftServer server) {
        ServerPlayerEntity player = server.getPlayerManager().getPlayer(bringTo);
        if (player == null || bringTicks++ > BRING_TICKS) {
            bringTo = null;
            return;
        }
        NpcEntity body = body(server);
        if (body != null) {
            Vec3d at = NpcSpots.near(player);
            if (at != null) {
                teleport(body, player.getServerWorld(), at, player.getPos());
                bringTo = null;
            }
            return; // Nowhere to stand (the player is flying, say): try again next tick.
        }
        ServerWorld world = server.getWorld(lastWorld);
        ChunkPos chunk = new ChunkPos(lastPos);
        if (world != null && bringTicks == 1) {
            world.getChunkManager().addTicket(ChunkTicketType.PORTAL, chunk, 3, lastPos);
        }
        if ((world == null || (bringTicks > 100 && world.shouldTickEntity(lastPos))) && NpcSpots.near(player) != null) {
            // Its chunk is there and it isn't: the body was lost. It gets a new one.
            spawnBody(player);
            bringTo = null;
        }
    }

    void teleport(NpcEntity body, ServerWorld world, Vec3d to, Vec3d facing) {
        body.getNavigation().stop();
        float yaw = NpcSpots.yaw(to, facing);
        body.teleport(world, to.x, to.y, to.z, java.util.Set.of(), yaw, 0);
        NpcEntity now = body(world.getServer()); // Another world means another entity.
        if (now != null) {
            now.setHeadYaw(yaw);
            now.setBodyYaw(yaw);
            remember(now);
        }
    }

    private void tickFollow(MinecraftServer server, @Nullable NpcEntity body) {
        ServerPlayerEntity player = server.getPlayerManager().getPlayer(owner);
        if (player == null || player.isSpectator() || !player.isAlive()) {
            return;
        }
        if (body == null || body.getWorld() != player.getWorld() || body.distanceTo(player) > CATCH_UP) {
            if (server.getTicks() % 20 == 0 && bringTo == null) {
                bring(player);
            }
            return;
        }
        double distance = body.distanceTo(player);
        if (distance < FOLLOW_TO) {
            body.getNavigation().stop();
        } else if (distance > FOLLOW_FROM && server.getTicks() % 10 == 0) {
            body.getNavigation().startMovingTo(player, distance > 9 ? 1.5 : 1.1);
        }
    }

    void tick(MinecraftServer server) {
        if (bringTo != null) {
            tickBring(server);
        }
        NpcEntity body = body(server);
        photo.tick(server, body);
        if (mode == Mode.FOLLOW && !photo.active()) {
            tickFollow(server, body);
        }
        voice.tick(server, this);
        if (texting > 0) {
            texting--;
        }
        if (body != null) {
            if (server.getTicks() % 20 == 0) {
                remember(body);
                NpcData.get(server).markDirty();
            }
            UUID with = SocialBots.talkingTo(this);
            NpcEntity.Pose pose = photo.aiming() ? NpcEntity.Pose.PHOTO
                    : SocialBots.inCall(this) ? (video ? NpcEntity.Pose.VIDEO : NpcEntity.Pose.CALL)
                    : texting > 0 ? NpcEntity.Pose.TEXTING : NpcEntity.Pose.NONE;
            body.setPhonePose(pose);
            body.watch(photo.active() ? photo.target(server)
                    : with != null && !video ? server.getPlayerManager().getPlayer(with) : null);
        }
    }

    // ---- on the phone ----

    /** Calls {@code player}; null when it rings, else why not. */
    @Nullable
    String call(ServerPlayerEntity player, boolean video) {
        String problem = SocialBots.call(player, this, video);
        if (problem == null) {
            this.video = video;
        }
        return problem;
    }

    /** Says something: on the call if it is on one, else out loud to everyone near. */
    boolean say(MinecraftServer server, String text) {
        if (SocialBots.say(server, this, text)) {
            voice.speak(text);
            return true;
        }
        NpcEntity body = body(server);
        if (body == null) {
            return false;
        }
        Text line = Text.translatable("chat.type.text", name, text);
        for (ServerPlayerEntity player : ((ServerWorld) body.getWorld()).getPlayers(p -> p.squaredDistanceTo(body) < 48 * 48)) {
            player.sendMessage(line);
        }
        return true;
    }

    /** Takes the phone out to type, then does {@code send} a moment later. */
    void type(MinecraftServer server, int length, Runnable send) {
        int ticks = 30 + Math.min(60, length);
        texting = Math.max(texting, ticks + 10);
        NpcServer.later(server, ticks, () -> {
            if (NpcServer.get(id) == this) {
                send.run();
            }
        });
    }

    @Override
    public void onMessage(ServerPlayerEntity from, String text) {
        MinecraftServer server = from.getServer();
        if (!auto) {
            return;
        }
        NpcWords.Reply reply = NpcWords.reply(this, from, text, false);
        type(server, reply.text().length(), () -> {
            SocialBots.read(server, this, from.getUuid());
            SocialBots.message(server, this, from.getUuid(), reply.text());
            act(server, from.getUuid(), reply.action());
        });
    }

    @Override
    public void onPost(ServerPlayerEntity author, SocialData.Post post) {
        if (!auto) {
            return;
        }
        MinecraftServer server = author.getServer();
        String text = NpcWords.comment();
        NpcServer.later(server, 20 + NpcWords.RANDOM.nextInt(60), () -> type(server, text.length(), () -> {
            SocialBots.like(server, this, post.id);
            SocialBots.comment(server, this, post.id, text);
        }));
    }

    @Override
    public void onComment(ServerPlayerEntity from, SocialData.Post post, String text) {
        if (!auto) {
            return;
        }
        MinecraftServer server = from.getServer();
        String answer = NpcWords.reply(this, from, text, false).withoutAction();
        type(server, answer.length(), () -> SocialBots.comment(server, this, post.id, answer));
    }

    @Override
    public void onCall(ServerPlayerEntity from, boolean video) {
        this.video = video;
        MinecraftServer server = from.getServer();
        NpcServer.later(server, RING_TICKS, () -> SocialBots.answer(server, this));
    }

    @Override
    public void onCallAnswered(ServerPlayerEntity player) {
        MinecraftServer server = player.getServer();
        if (auto) {
            NpcServer.later(server, 15, () -> sayTo(server, player.getUuid(), NpcWords.hello(player)));
        }
    }

    @Override
    public void onCallText(ServerPlayerEntity player, String text) {
        if (!auto) {
            return;
        }
        MinecraftServer server = player.getServer();
        NpcWords.Reply reply = NpcWords.reply(this, player, text, true);
        NpcServer.later(server, 15, () -> {
            if (sayTo(server, player.getUuid(), reply.text())) {
                act(server, player.getUuid(), reply.action());
            }
        });
    }

    @Override
    public void onCallEnded(UUID player, String reason) {
        voice.stop();
        MinecraftServer server = NpcServer.server();
        ServerPlayerEntity online = server == null ? null : server.getPlayerManager().getPlayer(player);
        if (auto && online != null && (reason.equals("missed") || reason.equals("declined"))) {
            String text = NpcWords.missed();
            type(server, text.length(), () -> SocialBots.message(server, this, player, text));
        }
    }

    /** Says {@code text} only if it is still on the call with {@code player}. */
    private boolean sayTo(MinecraftServer server, UUID player, String text) {
        return player.equals(SocialBots.talkingTo(this)) && say(server, text);
    }

    /** Does what was asked of it in a text or on a call. */
    private void act(MinecraftServer server, UUID from, NpcWords.Action action) {
        ServerPlayerEntity player = server.getPlayerManager().getPlayer(from);
        if (player == null) {
            return;
        }
        switch (action) {
            case CALL, VIDEO -> NpcServer.later(server, 30, () -> {
                ServerPlayerEntity there = server.getPlayerManager().getPlayer(from);
                if (there != null && NpcServer.get(id) == this) {
                    call(there, action == NpcWords.Action.VIDEO);
                }
            });
            case PHOTO -> photo.start(player, "", null);
            case FOLLOW -> {
                setMode(server, Mode.FOLLOW);
                bring(player);
            }
            case COME -> bring(player);
            case STAY -> setMode(server, Mode.STAY);
            case HANG_UP -> NpcServer.later(server, 50, () -> {
                if (from.equals(SocialBots.talkingTo(this))) {
                    SocialBots.hangUp(server, this);
                }
            });
            case NONE -> {
            }
        }
    }

    // ---- saving ----

    NbtCompound write() {
        NbtCompound nbt = new NbtCompound();
        nbt.putUuid("id", id);
        nbt.putString("name", name);
        nbt.putUuid("owner", owner);
        nbt.putString("mode", mode.name());
        nbt.putBoolean("auto", auto);
        nbt.putUuid("body", bodyId);
        nbt.putString("world", lastWorld.getValue().toString());
        nbt.putLong("pos", lastPos.asLong());
        return nbt;
    }

    static Npc read(NbtCompound nbt) {
        Npc npc = new Npc(nbt.getUuid("id"), nbt.getString("name"), nbt.getUuid("owner"));
        try {
            npc.mode = Mode.valueOf(nbt.getString("mode").toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            npc.mode = Mode.STAY;
        }
        npc.auto = nbt.getBoolean("auto");
        Identifier world = Identifier.tryParse(nbt.getString("world"));
        if (world != null) {
            npc.lastWorld = RegistryKey.of(RegistryKeys.WORLD, world);
        }
        npc.bodyId = nbt.getUuid("body");
        npc.lastPos = BlockPos.fromLong(nbt.getLong("pos"));
        return npc;
    }
}
