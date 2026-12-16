package io.github.efkrdnz.blocksocial.server;

import com.google.gson.JsonObject;
import io.github.efkrdnz.blockphone.item.PhoneItems;
import io.github.efkrdnz.blocksocial.net.SocialPayloads;
import io.github.efkrdnz.blocksocial.voice.SpeakerSound;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Util;

/** Lives only as long as its call. The server chooses the phone, dimension and recipients. */
final class SpeakerRelay {
    private final long id;
    private final SpeakerSession session;
    private final Audience first = new Audience();
    private final Audience second = new Audience();

    SpeakerRelay(long id, UUID caller, UUID callee) {
        this.id = id;
        this.session = new SpeakerSession(caller, callee);
    }

    void control(ServerPlayerEntity actor, JsonObject args) {
        String action = SocialServer.string(args, "action");
        if (!"leave".equals(action) && !ServerPlayNetworking.canSend(actor, SocialPayloads.SpeakerAudio.ID)) return;
        long ticket = args.has("ticket") ? args.get("ticket").getAsLong() : 0;
        MinecraftServer server = actor.getServer();
        long now = Util.getMeasuringTimeMs();
        boolean changed = session.refresh(eligible(server), now);
        boolean declined = "deny".equals(action) && (actor.getUuid().equals(session.first.owner)
                ? session.second.pending() : session.first.pending());
        if (session.control(actor.getUuid(), action, ticket, now)) {
            session.refresh(eligible(server), now);
            sync(server, declined ? actor.getUuid() : null);
        } else if (changed) {
            sync(server, null);
        }
    }

    private static boolean eligible(ServerPlayerEntity player) {
        return player != null && player.isAlive() && !player.isSpectator() && CallServer.allowed(player)
                && ServerPlayNetworking.canSend(player, SocialPayloads.SpeakerAudio.ID)
                && player.getInventory().contains(stack -> stack.isOf(PhoneItems.PHONE));
    }

    private boolean eligible(MinecraftServer server) {
        return session.ready() && eligible(server.getPlayerManager().getPlayer(session.first.owner))
                && eligible(server.getPlayerManager().getPlayer(session.second.owner));
    }

    void tick(MinecraftServer server) {
        if (!session.ready()) return;
        // Idle private calls need only an occasional refresh. Requests and frames check immediately.
        if (session.first.ticket() == 0 && session.second.ticket() == 0 && server.getTicks() % 20 != 0) return;
        if (session.refresh(eligible(server), Util.getMeasuringTimeMs())) sync(server, null);
    }

    private void sync(MinecraftServer server, UUID declinedBy) {
        if (!session.first.enabled()) first.stop(server);
        if (!session.second.enabled()) second.stop(server);
        status(server, session.first, declinedBy);
        status(server, session.second, declinedBy);
    }

    private void status(MinecraftServer server, SpeakerSession.Phone phone, UUID declinedBy) {
        if (!phone.ready()) return;
        ServerPlayerEntity player = server.getPlayerManager().getPlayer(phone.owner);
        if (player == null) return;
        SpeakerSession.Phone peer = session.other(phone);
        JsonObject event = new JsonObject();
        event.addProperty("id", id);
        event.addProperty("available", session.available());
        event.addProperty("enabled", phone.enabled());
        event.addProperty("pending", phone.pending());
        event.addProperty("requested", peer.pending());
        event.addProperty("sharing", peer.enabled());
        event.addProperty("ticket", peer.ticket());
        if (peer.owner.equals(declinedBy)) event.addProperty("declined", true);
        SocialServer.sendEvent(player, "call_speaker", event);
    }

    void stop(MinecraftServer server) {
        session.refresh(false, 0);
        first.stop(server);
        second.stop(server);
    }

    void play(ServerPlayerEntity source, ServerPlayerEntity phone, SocialPayloads.SpeakerVoice frame) {
        if (frame.call() != id || !SpeakerSound.valid(frame.data())) return;
        SpeakerSession.Phone target = session.route(source.getUuid(), frame.ticket(), frame.seq());
        if (target == null || !target.owner.equals(phone.getUuid())) return;
        if (!eligible(source) || !eligible(phone)) {
            tick(source.getServer());
            return;
        }
        Audience audience = target == session.first ? first : second;
        audience.play(phone, frame);
    }

    private final class Audience {
        private Set<UUID> listening = new HashSet<>();
        private Set<UUID> next = new HashSet<>();
        private int entity;

        void play(ServerPlayerEntity phone, SocialPayloads.SpeakerVoice frame) {
            MinecraftServer server = phone.getServer();
            if (entity != phone.getId()) stop(server);
            entity = phone.getId();
            SocialPayloads.SpeakerAudio sound = new SocialPayloads.SpeakerAudio(id, entity, frame.seq(), frame.data());
            for (ServerPlayerEntity listener : phone.getServerWorld().getPlayers()) {
                if (!listener.isAlive() || listener.isSpectator()
                        || !SpeakerSound.inRange(listener.squaredDistanceTo(phone))
                        || CallServer.inCall(listener.getUuid())
                        || !ServerPlayNetworking.canSend(listener, SocialPayloads.SpeakerAudio.ID)) continue;
                next.add(listener.getUuid());
                listening.remove(listener.getUuid());
                ServerPlayNetworking.send(listener, sound);
                if (next.size() == SpeakerSound.MAX_LISTENERS) break;
            }
            // Anything left belonged to the previous frame's audience only.
            stop(server);
            Set<UUID> empty = listening;
            listening = next;
            next = empty;
        }

        void stop(MinecraftServer server) {
            if (listening.isEmpty()) return;
            SocialPayloads.SpeakerAudio stop = new SocialPayloads.SpeakerAudio(id, entity, 0, new byte[0]);
            for (UUID uuid : listening) {
                ServerPlayerEntity listener = server.getPlayerManager().getPlayer(uuid);
                if (listener != null && ServerPlayNetworking.canSend(listener, SocialPayloads.SpeakerAudio.ID)) {
                    ServerPlayNetworking.send(listener, stop);
                }
            }
            listening.clear();
        }
    }
}
