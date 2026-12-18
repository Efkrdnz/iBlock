package io.github.efkrdnz.blocksocial.client.call;

import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blockphone.client.screen.PhoneText;
import io.github.efkrdnz.blocksocial.client.ui.SocialStyle;
import com.google.gson.JsonObject;
import io.github.efkrdnz.blockphone.client.api.PhoneNotifications;
import io.github.efkrdnz.blockphone.client.api.PhoneRingtones;
import io.github.efkrdnz.blockphone.client.handheld.HandheldPhone;
import io.github.efkrdnz.blockphone.client.screen.PhoneFrame;
import io.github.efkrdnz.blockphone.client.screen.PhoneHomeScreen;
import io.github.efkrdnz.blockphone.client.screen.PhoneScreen;
import io.github.efkrdnz.blockphone.sound.Ringtones;
import io.github.efkrdnz.blocksocial.BlockSocial;
import io.github.efkrdnz.blocksocial.client.api.PhoneCalls;
import io.github.efkrdnz.blocksocial.client.net.SocialClient;
import io.github.efkrdnz.blocksocial.client.net.SocialException;
import io.github.efkrdnz.blocksocial.client.voice.CallAudio;
import io.github.efkrdnz.blocksocial.client.voice.NearbyVoice;
import io.github.efkrdnz.blocksocial.client.voice.VoiceText;
import io.github.efkrdnz.blocksocial.net.SocialPayloads;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.client.util.InputUtil;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * The phone's calls: at most one at a time, made or taken from the phone, and kept going
 * when the phone is put away (a bar at the top of the screen shows it, and a key answers
 * or hangs up).
 */
public final class Calls {
    public enum State {
        IDLE,
        /** Dialling: the server has not reached the other phone yet. */
        CALLING,
        /** The other phone is ringing. */
        RINGING,
        INCOMING,
        ACTIVE,
        /** Just ended: shows why for a moment. */
        ENDED
    }

    private static final long ENDED_SHOWN_MS = 2500;
    private static final int GREEN = 0xFF2FA35A;
    private static final int RED = 0xFFD03A3A;

    private static State state = State.IDLE;
    private static long id;
    private static String peer = "";
    private static String name = "";
    private static long activeSince;
    private static long endedAt;
    private static Text ended = Text.empty();
    @Nullable
    private static CallAudio audio;
    private static boolean virtualMuted;
    private static boolean incomingShown;
    /** Hung up before the server gave the call its id: end it as soon as it does. */
    private static boolean cancelWhenPlaced;
    private static int ticks;
    private static KeyBinding key;
    /** The call on the phone in hand, while the big phone is put away (see {@link #showInHand}). */
    @Nullable
    private static CallScreen handScreen;
    /** Whether a phone screen was open last tick: closing the phone during a call leaves it in hand. */
    private static boolean phoneWasOpen;
    private static State lastState = State.IDLE;
    /** The other end, when it is not a player (see {@link PhoneCalls}); null for a player. */
    @Nullable
    private static PhoneCalls.Callee callee;
    private static final long SAID_SHOWN_MS = 9000;
    /** The other end is someone the server plays (an NPC, see SocialBots): they read what you type. */
    private static boolean bot;
    /** The entity whose selfie is their picture on a video call; -1 for none. */
    private static int botEntity = -1;
    private static String said = "";
    private static long saidAt;

    private Calls() {
    }

    public static void init() {
        key = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.blocksocial.call", InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_Y, "key.categories.blocksocial"));
        SocialClient.addListener(Calls::onEvent);
        VideoCall.init();
        ClientPlayNetworking.registerGlobalReceiver(SocialPayloads.SpeakerAudio.ID,
                (payload, context) -> NearbyVoice.receive(context.client(), payload));
        ClientPlayNetworking.registerGlobalReceiver(SocialPayloads.CallAudio.ID, (payload, context) -> {
            if (audio != null && state == State.ACTIVE) {
                audio.receive(payload);
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> tick(client));
        HudRenderCallback.EVENT.register((ctx, counter) -> drawHud(ctx));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(Calls::reset));
        // On the phone's other screens, a green bar over the status bar leads back to the call.
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (!(screen instanceof PhoneScreen) || screen instanceof CallScreen) {
                return;
            }
            ScreenEvents.afterRender(screen).register((s, ctx, mouseX, mouseY, delta) -> drawPhoneBar(ctx, s.width, s.height));
            ScreenMouseEvents.allowMouseClick(screen).register((s, mouseX, mouseY, button) -> {
                if (button == 0 && overPhoneBar(s.width, s.height, mouseX, mouseY)) {
                    client.setScreen(new CallScreen(s));
                    return false;
                }
                return true;
            });
        });
    }

    public static State state() {
        return state;
    }

    public static String peer() {
        return peer;
    }

    public static String name() {
        return name;
    }

    /** The other end of the call when it is not a player, or null. */
    @Nullable
    public static PhoneCalls.Callee callee() {
        return callee;
    }

    /** Whether the other end is an NPC on the server: not a player, and not a {@link PhoneCalls.Callee}. */
    public static boolean withBot() {
        return bot;
    }

    /** The NPC holding the phone at the other end of a video call, if it is close enough to be seen. */
    @Nullable
    static net.minecraft.entity.Entity botOnVideo() {
        var world = MinecraftClient.getInstance().world;
        return bot && state == State.ACTIVE && VideoCall.isVideoCall() && botEntity >= 0 && world != null
                ? world.getEntityById(botEntity) : null;
    }

    /** Whether you type to the other end rather than talk. */
    static boolean typed() {
        return bot || (callee != null && callee.typing(peer));
    }

    /** True while they are working out an answer. */
    static boolean thinking() {
        return callee != null && callee.thinking(peer);
    }

    /** What they last said, when it is shown as text; null for none. */
    @Nullable
    static String subtitle() {
        if (bot) {
            return Util.getMeasuringTimeMs() - saidAt < SAID_SHOWN_MS ? said : null;
        }
        return callee != null ? callee.subtitle(peer) : null;
    }

    /** Sends what you typed to the other end. */
    static void say(String text) {
        if (callee != null) {
            callee.say(peer, text);
        } else if (bot) {
            JsonObject args = new JsonObject();
            args.addProperty("id", id);
            args.addProperty("text", text);
            SocialClient.request("call_say", args);
        }
    }

    private static void setBot(JsonObject json) {
        bot = json.has("bot");
        botEntity = bot ? json.get("bot").getAsInt() : -1;
    }

    /** Draws the other end's face: a player's head, or what the mod taking the call draws. */
    public static void drawFace(DrawContext ctx, int x, int y, int size) {
        if (callee != null) {
            if (PhoneAppearance.modern()) ModernUi.finishLayer(ctx);
            callee.drawFace(ctx, peer, x, y, size);
            if (PhoneAppearance.modern()) {
                SocialStyle.corners(ctx, x, y, size, size, size / 2, ModernUi.colors().bg());
            }
        } else {
            io.github.efkrdnz.blocksocial.client.ui.PlayerFaces.draw(ctx, peer, x, y, size);
        }
    }

    /** Whether calls are on: on this server, and not already in one. */
    public static boolean canCall() {
        return SocialClient.available() && SocialClient.callsAllowed() && (state == State.IDLE || state == State.ENDED);
    }

    public static boolean busy() {
        return state != State.IDLE && state != State.ENDED;
    }

    @Nullable
    public static CallAudio audio() {
        return audio;
    }

    /** Milliseconds since the call was answered. */
    public static long duration() {
        return state == State.ACTIVE ? Util.getMeasuringTimeMs() - activeSince : 0;
    }

    public static Text endedReason() {
        return ended;
    }

    public static KeyBinding key() {
        return key;
    }

    /** Calls {@code peer}. */
    public static void call(String peerId, String peerName) {
        call(peerId, peerName, false);
    }

    /** Calls {@code peer}, with video (your camera on) or without. */
    public static void call(String peerId, String peerName, boolean video) {
        PhoneCalls.Callee other = PhoneCalls.callee(peerId);
        if (other != null) {
            // Not a player: no server, the mod taking the call plays the other end.
            if (busy()) {
                return;
            }
            callee = other;
            bot = false;
            VideoCall.begin(video, true);
            state = State.RINGING;
            id = 0;
            peer = peerId;
            name = peerName;
            cancelWhenPlaced = false;
            ticks = 0;
            other.dial(peerId, video);
            return;
        }
        if (!canCall()) {
            return;
        }
        callee = null;
        bot = false;
        VideoCall.begin(video, false);
        state = State.CALLING;
        id = 0;
        peer = peerId;
        name = peerName;
        cancelWhenPlaced = false;
        ticks = 0;
        JsonObject args = new JsonObject();
        args.addProperty("to", peerId);
        args.addProperty("video", video);
        SocialClient.request("call", args).whenComplete((json, error) -> {
            if (state != State.CALLING && !cancelWhenPlaced) {
                return;
            }
            if (error != null) {
                if (!cancelWhenPlaced) {
                    finish(SocialException.describe(error));
                }
                return;
            }
            id = json.get("id").getAsLong();
            if (cancelWhenPlaced) {
                cancelWhenPlaced = false;
                sendEnd();
                return;
            }
            setBot(json);
            if (bot && state == State.CALLING) {
                state = State.RINGING; // They have no game of their own to say that it rings.
            }
        });
    }

    public static void answer() {
        if (state != State.INCOMING) {
            return;
        }
        PhoneRingtones.stopRinging();
        JsonObject args = new JsonObject();
        args.addProperty("id", id);
        long answering = id;
        SocialClient.request("call_answer", args).whenComplete((json, error) -> {
            if (id != answering || state != State.INCOMING) {
                return;
            }
            if (error != null) {
                finish(SocialException.describe(error));
            } else {
                begin();
            }
        });
    }

    /** A call to a contact that is not a player was answered (see {@link PhoneCalls#answered}). */
    public static void remoteAnswered(String peerId) {
        if (callee != null && peer.equals(peerId) && (state == State.CALLING || state == State.RINGING)) {
            begin();
        }
    }

    /** A call to a contact that is not a player ended on their side. */
    public static void remoteEnded(String peerId, Text reason) {
        if (callee != null && peer.equals(peerId) && busy()) {
            finish(reason);
        }
    }

    /** Hangs up, declines or stops calling. */
    public static void hangUp() {
        if (callee != null) {
            if (busy()) {
                boolean talking = state == State.ACTIVE;
                finish(Text.translatable(talking ? "call.blocksocial.ended.hangup" : "call.blocksocial.ended.cancelled"));
                callee.hungUp(peer);
            }
            return;
        }
        switch (state) {
            case CALLING -> {
                if (id == 0) {
                    cancelWhenPlaced = true;
                } else {
                    sendEnd();
                }
                finish(Text.translatable("call.blocksocial.ended.cancelled"));
            }
            case RINGING -> {
                sendEnd();
                finish(Text.translatable("call.blocksocial.ended.cancelled"));
            }
            case INCOMING -> {
                sendEnd();
                finish(Text.translatable("call.blocksocial.ended.declined_by_you"));
            }
            case ACTIVE -> {
                sendEnd();
                finish(Text.translatable("call.blocksocial.ended.hangup"));
            }
            default -> {
            }
        }
    }

    public static void toggleMute() {
        if (audio != null) {
            audio.setMuted(!audio.muted());
        } else if (callee != null) {
            virtualMuted = !virtualMuted;
        }
    }

    /** Whether you're muted: on a player call or one with a contact that hears you. */
    public static boolean muted() {
        return audio != null ? audio.muted() : virtualMuted;
    }

    /** Whether you muted yourself on a call with a contact that isn't a player. */
    public static boolean virtualMuted() {
        return audio == null && callee != null && virtualMuted;
    }

    /** Whether this call has a mute button: with a player, or a contact that hears you. */
    public static boolean canMute() {
        return (audio != null && !bot) || (callee != null && callee.hears(peer));
    }

    /** 0 to 1: how loud they are right now. */
    public static float peerLevel() {
        if (audio != null) {
            return audio.peerLevel();
        }
        return callee != null && state == State.ACTIVE ? callee.level(peer) : 0;
    }

    private static void sendEnd() {
        JsonObject args = new JsonObject();
        args.addProperty("id", id);
        SocialClient.request("call_end", args);
    }

    private static void onEvent(String type, JsonObject json) {
        long eventId = json.has("id") ? json.get("id").getAsLong() : -1;
        switch (type) {
            case "call_speaker" -> Speakerphone.update(eventId, json);
            case "call_incoming" -> {
                if (busy()) {
                    if (callee != null && eventId > 0) {
                        // On a call the server doesn't know about: busy.
                        JsonObject args = new JsonObject();
                        args.addProperty("id", eventId);
                        SocialClient.request("call_end", args);
                    }
                    return; // The server does not ring busy phones; just in case.
                }
                callee = null;
                state = State.INCOMING;
                id = eventId;
                peer = json.get("from").getAsString();
                name = json.get("name").getAsString();
                setBot(json);
                VideoCall.begin(json.has("video") && json.get("video").getAsBoolean(), false);
                incomingShown = false;
                ticks = 0;
                PhoneRingtones.startRinging();
                JsonObject args = new JsonObject();
                args.addProperty("id", id);
                args.addProperty("ringtone", PhoneRingtones.loud() ? PhoneRingtones.selected() : Ringtones.SILENT);
                SocialClient.request("call_ringing", args);
            }
            case "call_bot" -> {
                if (eventId == id && bot) {
                    setBot(json);
                }
            }
            case "call_say" -> {
                if (eventId == id && state == State.ACTIVE) {
                    said = json.get("text").getAsString();
                    saidAt = Util.getMeasuringTimeMs();
                }
            }
            case "call_ringing" -> {
                if (eventId == id && state == State.CALLING) {
                    state = State.RINGING;
                }
            }
            case "call_active" -> {
                if (eventId == id && (state == State.CALLING || state == State.RINGING)) {
                    begin();
                }
            }
            case "call_end" -> {
                if (eventId != id || !busy()) {
                    return;
                }
                String reason = json.has("reason") ? json.get("reason").getAsString() : "hangup";
                boolean missed = state == State.INCOMING;
                finish(Text.translatable(missed ? "call.blocksocial.ended.missed_by_you" : "call.blocksocial.ended." + reason));
                if (missed) {
                    PhoneNotifications.post(BlockSocial.id("messages"), Text.translatable("call.blocksocial.missed", name), null);
                }
            }
            default -> {
            }
        }
    }

    private static void begin() {
        PhoneRingtones.stopRinging();
        NearbyVoice.reset();
        state = State.ACTIVE;
        activeSince = Util.getMeasuringTimeMs();
        said = "";
        // An NPC can't hear: the microphone stays off.
        audio = callee == null ? new CallAudio(!bot) : null;
        virtualMuted = false;
        note(SoundEvents.BLOCK_NOTE_BLOCK_BIT.value(), 18, 0.5F);
    }

    private static void finish(Text reason) {
        Speakerphone.reset();
        boolean wasOn = state == State.ACTIVE;
        PhoneRingtones.stopRinging();
        if (audio != null) {
            audio.stop();
            audio = null;
        }
        VideoCall.end();
        state = State.ENDED;
        ended = reason;
        endedAt = Util.getMeasuringTimeMs();
        if (wasOn) {
            note(SoundEvents.BLOCK_NOTE_BLOCK_BIT.value(), 6, 0.5F);
        }
    }

    private static void reset() {
        Speakerphone.reset();
        NearbyVoice.reset();
        if (callee != null && busy()) {
            callee.hungUp(peer);
        }
        callee = null;
        bot = false;
        PhoneRingtones.stopRinging();
        if (audio != null) {
            audio.stop();
            audio = null;
        }
        VideoCall.end();
        state = State.IDLE;
        id = 0;
        if (handScreen != null) {
            HandheldPhone.stopShowing(handScreen);
            handScreen = null;
        }
    }

    private static void tick(MinecraftClient client) {
        NearbyVoice.tick(client);
        if (state == State.ACTIVE && audio != null) Speakerphone.tick(id);
        while (key.wasPressed()) {
            if (state == State.INCOMING) {
                answer();
            } else if (busy()) {
                hangUp();
            }
        }
        ticks++;
        showInHand(client);
        switch (state) {
            case ENDED -> {
                if (Util.getMeasuringTimeMs() - endedAt > ENDED_SHOWN_MS) {
                    state = State.IDLE;
                }
            }
            case RINGING -> {
                // The ring you hear while the other phone rings.
                if (ticks % 60 == 0 || ticks % 60 == 5) {
                    note(SoundEvents.BLOCK_NOTE_BLOCK_FLUTE.value(), 9, 0.35F);
                }
            }
            case INCOMING -> {
                // Opening the phone while it rings shows the call.
                if (!incomingShown && client.currentScreen instanceof PhoneScreen screen && !(screen instanceof CallScreen)) {
                    incomingShown = true;
                    client.setScreen(new CallScreen(screen));
                }
            }
            default -> {
            }
        }
    }

    /**
     * The call stays on the phone in hand, live, when the phone is put away during it (and comes
     * up there when a call starts with the phone in hand and put away), instead of the little
     * window in the corner. Enter or right-click lifts it to the big phone again.
     */
    private static void showInHand(MinecraftClient client) {
        boolean phoneOpen = client.currentScreen instanceof PhoneScreen;
        boolean started = (state == State.INCOMING || state == State.CALLING) && lastState != state
                && (lastState == State.IDLE || lastState == State.ENDED);
        if (state == State.IDLE) {
            if (handScreen != null) {
                HandheldPhone.stopShowing(handScreen);
                handScreen = null;
            }
        } else if (client.currentScreen == null && HandheldPhone.isHolding(client.player) && (phoneWasOpen || started)) {
            if (handScreen == null) {
                handScreen = new CallScreen(new PhoneHomeScreen());
            }
            HandheldPhone.showScreen(handScreen);
        }
        phoneWasOpen = phoneOpen;
        lastState = state;
    }

    /** Whether the call shows on the phone in hand now (so the corner window is not needed). */
    private static boolean inHand(MinecraftClient client) {
        return handScreen != null && HandheldPhone.isMirroring(handScreen) && HandheldPhone.isHolding(client.player);
    }

    private static void note(net.minecraft.sound.SoundEvent sound, int key, float volume) {
        MinecraftClient.getInstance().getSoundManager().play(
                PositionedSoundInstance.master(sound, (float) Math.pow(2, (key - 12) / 12.0), volume));
    }

    /** One line about the call, for the bars. */
    public static Text line() {
        if (Speakerphone.sharing()) return Text.translatable("call.blocksocial.sky.sharing");
        if (Speakerphone.enabled()) return Text.translatable("call.blocksocial.sky.speaker_on");
        if (Speakerphone.requested()) return Text.translatable("call.blocksocial.sky.request");
        return switch (state) {
            case CALLING -> Text.translatable("call.blocksocial.calling_name", name);
            case RINGING -> Text.translatable("call.blocksocial.ringing_name", name);
            case INCOMING -> Text.translatable("call.blocksocial.incoming_name", name);
            case ACTIVE -> Text.translatable("call.blocksocial.active_name", name, VoiceText.time((int) duration()));
            case ENDED -> ended;
            case IDLE -> Text.empty();
        };
    }

    // ---- the bar at the top of the game screen, with the phone put away ----

    private static void drawHud(DrawContext ctx) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (state == State.IDLE || client.currentScreen != null || client.options.hudHidden || inHand(client)) {
            return;
        }
        if (state == State.ACTIVE && VideoCall.showsVideo()) {
            // The call shrunk to a little window in the corner; it carries on while you play.
            int w = PIP_W;
            int h = PIP_H;
            drawPip(ctx, ctx.getScaledWindowWidth() - w - 6, 6, w, h);
            Text hint = Text.translatable("call.blocksocial.hud.hang_up", key.getBoundKeyLocalizedText());
            var font = client.textRenderer;
            int hx = ctx.getScaledWindowWidth() - 6 - font.getWidth(hint);
            ctx.fill(hx - 3, 6 + h + 2, ctx.getScaledWindowWidth() - 3, 6 + h + 13, 0x90000000);
            ctx.drawText(font, hint, hx, 6 + h + 4, 0xFFD8F0E0, false);
            return;
        }
        Text line = line();
        Text hint = switch (state) {
            case INCOMING -> Text.translatable("call.blocksocial.hud.answer", key.getBoundKeyLocalizedText());
            case CALLING, RINGING, ACTIVE -> Text.translatable("call.blocksocial.hud.hang_up", key.getBoundKeyLocalizedText());
            default -> null;
        };
        var font = client.textRenderer;
        int w = Math.max(font.getWidth(line), hint == null ? 0 : font.getWidth(hint)) + 24;
        int h = hint == null ? 14 : 24;
        int x = (ctx.getScaledWindowWidth() - w) / 2;
        int y = 4;
        boolean blink = state == State.INCOMING && Util.getMeasuringTimeMs() / 500 % 2 == 0;
        int color = state == State.ENDED ? 0xE0303040 : state == State.INCOMING ? (blink ? 0xF02FA35A : 0xF0258048) : 0xE0207040;
        ctx.fill(x + 1, y, x + w - 1, y + h, color);
        ctx.fill(x, y + 1, x + w, y + h - 1, color);
        CallScreen.drawHandset(ctx, x + 6, y + 3, 0xFFFFFFFF);
        ctx.drawText(font, line, x + 18, y + 3, 0xFFFFFFFF, false);
        if (hint != null) {
            ctx.drawText(font, hint, x + 18, y + 13, 0xFFD8F0E0, false);
        }
    }

    // ---- the call shrunk to a little window ----

    static final int PIP_W = 64;
    static final int PIP_H = 114;

    /**
     * The call as a little window: their video (or face) filling it, yours in a corner, and
     * who and how long along the bottom.
     */
    static void drawPip(DrawContext ctx, int x, int y, int w, int h) {
        var font = MinecraftClient.getInstance().textRenderer;
        ctx.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xFF0B0B10);
        ctx.fill(x, y, x + w, y + h, 0xFF1A2A24);
        if (!VideoCall.drawRemote(ctx, x, y, w, h)) {
            int face = Math.min(w, h) / 2;
            drawFace(ctx, x + (w - face) / 2, y + (h - face) / 2 - 6, face);
        }
        int sw = w / 3;
        int sh = sw * 16 / 9;
        if (VideoCall.cameraOn()) {
            ctx.fill(x + w - sw - 3, y + 2, x + w - 1, y + sh + 4, 0xFFFFFFFF);
            VideoCall.drawSelf(ctx, x + w - sw - 2, y + 3, sw, sh);
        }
        ctx.fill(x, y + h - 11, x + w, y + h, 0xA0000000);
        String label = Speakerphone.sharing() || Speakerphone.enabled() || Speakerphone.requested()
                ? line().getString() : name;
        String line = font.trimToWidth(label, w - 34);
        ctx.drawText(font, line, x + 2, y + h - 10, 0xFFFFFFFF, false);
        String time = VoiceText.time((int) duration());
        ctx.drawText(font, time, x + w - 2 - font.getWidth(time), y + h - 10, 0xFFB0F0C0, false);
    }

    /** Where the little window goes beside the big phone, or null when there is no room. */
    @Nullable
    private static int[] phonePip(int width, int height) {
        if (state != State.ACTIVE || !VideoCall.showsVideo()) {
            return null;
        }
        PhoneFrame frame = PhoneFrame.centered(width, height);
        int x = frame.screenRight() + PhoneFrame.BEZEL + 8;
        if (x + PIP_W > width - 4) {
            return null;
        }
        return new int[] {x, frame.screenTop()};
    }

    // ---- the bar over the phone's status bar, on its other screens ----

    private static boolean showPhoneBar() {
        return state == State.CALLING || state == State.RINGING || state == State.ACTIVE || state == State.INCOMING;
    }

    private static void drawPhoneBar(DrawContext ctx, int width, int height) {
        if (!showPhoneBar()) {
            return;
        }
        int[] pip = phonePip(width, height);
        if (pip != null) {
            drawPip(ctx, pip[0], pip[1], PIP_W, PIP_H);
        }
        PhoneFrame frame = PhoneFrame.centered(width, height);
        var font = MinecraftClient.getInstance().textRenderer;
        Text line = line();
        if (frame.modern()) {
            int heightPx = frame.contentTop() - frame.screenTop();
            ModernUi.round(ctx, frame.screenLeft() + 3, frame.screenTop() + 1, frame.screenWidth() - 6, heightPx - 2, 7,
                    state == State.INCOMING ? SocialStyle.RED : SocialStyle.GREEN);
            String label = PhoneText.fit(font, line.getString(), frame.screenWidth() - 18);
            ctx.drawText(font, label, frame.screenLeft() + (frame.screenWidth() - font.getWidth(label)) / 2,
                    frame.screenTop() + (heightPx - 8) / 2, 0xFFFFFFFF, false);
            return;
        }
        ctx.fill(frame.screenLeft(), frame.screenTop(), frame.screenRight(), frame.screenTop() + PhoneFrame.STATUS_BAR,
                state == State.INCOMING ? RED : GREEN);
        String shown = font.trimToWidth(line.getString(), frame.screenWidth() - 6);
        ctx.drawText(font, shown, frame.screenLeft() + (frame.screenWidth() - font.getWidth(shown)) / 2, frame.screenTop() + 2, 0xFFFFFFFF, false);
    }

    private static boolean overPhoneBar(int width, int height, double mouseX, double mouseY) {
        if (!showPhoneBar()) {
            return false;
        }
        int[] pip = phonePip(width, height);
        if (pip != null && mouseX >= pip[0] && mouseX < pip[0] + PIP_W && mouseY >= pip[1] && mouseY < pip[1] + PIP_H) {
            return true;
        }
        PhoneFrame frame = PhoneFrame.centered(width, height);
        return mouseX >= frame.screenLeft() && mouseX < frame.screenRight()
                && mouseY >= frame.screenTop() && mouseY < frame.contentTop();
    }
}
