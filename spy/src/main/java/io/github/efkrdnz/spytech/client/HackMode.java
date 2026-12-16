package io.github.efkrdnz.spytech.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.efkrdnz.blocktech.client.PetFeedScreen;
import io.github.efkrdnz.blocktech.client.TechDevice;
import io.github.efkrdnz.spytech.item.SpyItems;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.client.util.InputUtil;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * Hack mode: press G (with a GhostNet Chip on you) and GhostNet marks every phone, camera,
 * printer, MinePro and door in reach. Look at one to pick it, then press 1 to 4 for what to do.
 * While hack mode is on the number keys don't change your hotbar slot.
 */
public final class HackMode {
    /** One thing you can do to a target, on number key {@code index + 1}. */
    public record Action(String key, boolean hack) {
        public Text label() {
            return Text.translatable("spytech.action." + key);
        }
    }

    private static KeyBinding toggleKey;
    private static boolean on;
    private static final List<SpyTarget> targets = new ArrayList<>();
    private static boolean scanning;
    private static int scanTicks;
    @Nullable
    private static String selected;
    private static double range = 32;

    // The hack being run.
    @Nullable
    private static String jobId;
    private static String jobAction = "";
    private static long jobStartedAt;
    private static int jobTicks;
    private static boolean jobFirewall;
    /** The hack goes through a hijacked camera: you aren't pointing your phone at anything. */
    private static boolean jobVia;
    /** The target of the hack being run, as last seen. */
    @Nullable
    private static SpyTarget jobTarget;
    /** The target is fighting back: the hack stands still at {@link #heldAt}. */
    private static boolean jobHeld;
    private static float heldAt;

    // A small card under the crosshair for a moment: "Bug planted", "Out of range"...
    @Nullable
    private static Text toastTitle;
    @Nullable
    private static Text toastDetail;
    private static String toastIcon = "check";
    private static int toastColor;
    private static long toastAt;

    private HackMode() {
    }

    static void register() {
        toggleKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.spytech.hack_mode",
                InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_G, "key.categories.spytech"));
        ClientTickEvents.START_CLIENT_TICK.register(HackMode::takeNumberKeys);
        ClientTickEvents.END_CLIENT_TICK.register(HackMode::tick);
    }

    public static String keyName() {
        return toggleKey == null ? "G" : toggleKey.getBoundKeyLocalizedText().getString();
    }

    public static boolean on() {
        return on;
    }

    public static List<SpyTarget> targets() {
        return targets;
    }

    @Nullable
    public static String selected() {
        return selected;
    }

    static void select(@Nullable String id) {
        selected = id;
    }

    public static double range() {
        return range;
    }

    @Nullable
    public static String jobId() {
        return jobId;
    }

    public static String jobAction() {
        return jobAction;
    }

    public static boolean jobFirewall() {
        return jobFirewall;
    }

    public static boolean jobHeld() {
        return jobHeld;
    }

    public static boolean jobVia() {
        return jobVia;
    }

    /** The target of the hack being run, or null. Kept up to date while it's in the scan. */
    @Nullable
    public static SpyTarget jobTarget() {
        if (jobId == null) {
            return null;
        }
        SpyTarget now = target(jobId);
        if (now != null) {
            jobTarget = now;
        }
        return jobTarget;
    }

    /** The target started (or stopped) fighting back. */
    static void held(boolean held) {
        if (jobId == null) {
            return;
        }
        if (held && !jobHeld) {
            heldAt = progress();
            jobHeld = true;
            MinecraftClient.getInstance().getSoundManager().play(
                    PositionedSoundInstance.master(SoundEvents.BLOCK_NOTE_BLOCK_DIDGERIDOO.value(), 1.4f, 0.6f));
        } else if (!held && jobHeld) {
            jobHeld = false;
            jobStartedAt = System.currentTimeMillis() - (long) (heldAt * jobTicks * 50);
        }
    }

    /** How far along the running hack is, 0 to 1, or -1 when none is running. */
    public static float progress() {
        if (jobId == null) {
            return -1;
        }
        if (jobHeld) {
            return heldAt;
        }
        return Math.min(1, (System.currentTimeMillis() - jobStartedAt) / (jobTicks * 50f));
    }

    /** How long a toast stays up, in ms. */
    static final long TOAST_MS = 2_600;

    /** Draws the latest toast, centred on x, if it is still up. */
    static void drawToast(net.minecraft.client.gui.DrawContext ctx, net.minecraft.client.font.TextRenderer font, int x, int y) {
        long since = System.currentTimeMillis() - toastAt;
        if (toastTitle == null || since > TOAST_MS) {
            return;
        }
        float alpha = since < 150 ? since / 150f : since > TOAST_MS - 400 ? (TOAST_MS - since) / 400f : 1;
        int rise = since < 150 ? (int) ((150 - since) / 40) : 0;
        Hud.toast(ctx, font, x, y + rise, toastIcon, toastColor, toastTitle, toastDetail, alpha);
    }

    static boolean toastShowing() {
        return toastTitle != null && System.currentTimeMillis() - toastAt < TOAST_MS;
    }

    public static boolean hasChip(MinecraftClient client) {
        return client.player != null && SpyItems.carries(client.player, SpyItems.GHOSTNET_CHIP);
    }

    /** Turns hack mode on or off, as the G key does. */
    public static void toggle() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (on) {
            off();
            client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.BLOCK_BEACON_DEACTIVATE, 1.6f, 0.5f));
            return;
        }
        if (!SpyClient.available()) {
            message(Text.translatable("spytech.error.unavailable"));
            return;
        }
        if (!SpyClient.jailbroken()) {
            message(Text.translatable("spytech.need_jailbreak"));
            return;
        }
        if (!hasChip(client)) {
            message(Text.translatable("spytech.need_chip"));
            return;
        }
        on = true;
        scanTicks = 99;
        client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.BLOCK_BEACON_ACTIVATE, 1.8f, 0.6f));
    }

    public static void off() {
        on = false;
        targets.clear();
        selected = null;
    }

    private static void tick(MinecraftClient client) {
        while (toggleKey.wasPressed()) {
            // Under attack with a firewall, G fights back instead.
            if (SpyClient.canFightBack()) {
                SpyClient.fightBack();
            } else {
                toggle();
            }
        }
        Tracking.tick(client);
        if (jobId != null && !jobHeld && progress() >= 1 && System.currentTimeMillis() - jobStartedAt > jobTicks * 50L + 3_000) {
            jobId = null; // no answer came: forget it
        }
        if (!on) {
            return;
        }
        if (client.player == null || !hasChip(client)) {
            off();
            return;
        }
        if (++scanTicks >= 10 && !scanning) {
            scanTicks = 0;
            scan();
        }
    }

    private static void scan() {
        scanning = true;
        SpyClient.request("scan", new JsonObject()).whenComplete((json, error) -> MinecraftClient.getInstance().execute(() -> {
            scanning = false;
            if (error != null || !on) {
                return;
            }
            targets.clear();
            for (JsonElement entry : json.getAsJsonArray("targets")) {
                targets.add(SpyTarget.of(entry.getAsJsonObject()));
            }
            range = json.get("range").getAsDouble();
        }));
    }

    @Nullable
    public static SpyTarget target(@Nullable String id) {
        if (id == null) {
            return null;
        }
        for (SpyTarget target : targets) {
            if (target.id().equals(id)) {
                return target;
            }
        }
        return null;
    }

    /** What you can do to this target right now. */
    public static List<Action> actions(SpyTarget target) {
        if (target.mine()) {
            return List.of();
        }
        Action overload = new Action("overload", true);
        return switch (target.kind()) {
            case "player" -> target.bugged()
                    ? List.of(new Action("eyes", false), new Action("ring", false), new Action("track", false), overload)
                    : List.of(new Action("bug", true));
            case "camera" -> target.access() > 0
                    ? List.of(new Action("watch", false), new Action("jam", true), overload)
                    : List.of(new Action("hijack", true), new Action("jam", true), overload);
            case "minepro" -> target.access() > 0
                    ? List.of(new Action("watch", false), overload)
                    : List.of(new Action("tap", true), overload);
            case "printer" -> List.of(new Action("junk", true), new Action("storm", true), overload);
            case "door" -> List.of(new Action(target.open() ? "close" : "open", true),
                    new Action(target.locked() > 0 ? "unlock" : "lock", true));
            default -> List.of();
        };
    }

    /** Number keys pick an action while hack mode is on, before the game sees them. */
    private static void takeNumberKeys(MinecraftClient client) {
        if (!on || client.currentScreen != null) {
            return;
        }
        KeyBinding[] keys = client.options.hotbarKeys;
        for (int i = 0; i < 4; i++) {
            while (keys[i].wasPressed()) {
                SpyTarget target = target(selected);
                if (target != null) {
                    List<Action> actions = actions(target);
                    if (i < actions.size()) {
                        act(target, actions.get(i), null);
                    }
                }
            }
        }
    }

    /** Does an action to a target; {@code via} is the camera the hack goes through, if any. */
    public static void act(SpyTarget target, Action action, @Nullable String via) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (action.hack()) {
            jobTarget = target;
            JsonObject args = new JsonObject();
            args.addProperty("kind", target.kind());
            args.addProperty("id", target.id());
            args.addProperty("action", action.key());
            if (via != null) {
                args.addProperty("via", via);
            }
            SpyClient.request("hack", args).exceptionally(error -> {
                client.execute(() -> toast("cross", Hud.DANGER, SpyException.describe(error), null));
                return null;
            });
            return;
        }
        switch (action.key()) {
            case "eyes" -> client.setScreen(new EyesScreen(client.currentScreen, UUID.fromString(target.id()), target.name()));
            case "ring" -> simple("ring", target, Text.translatable("spytech.toast.ringing", target.name()));
            case "track" -> {
                Tracking.start(UUID.fromString(target.id()), target.name());
                toast("pin", Hud.OWNED, Text.translatable("spytech.toast.tracking", target.name()), null);
            }
            case "unbug" -> {
                Tracking.stop(UUID.fromString(target.id()));
                simple("unbug", target, Text.translatable("spytech.toast.unbugged", target.name()));
            }
            case "watch" -> watch(target, client.currentScreen);
            default -> {
            }
        }
    }

    private static void simple(String request, SpyTarget target, Text done) {
        JsonObject args = new JsonObject();
        args.addProperty("id", target.id());
        MinecraftClient client = MinecraftClient.getInstance();
        SpyClient.request(request, args).whenComplete((json, error) -> client.execute(() -> {
            if (error != null) {
                toast("cross", Hud.DANGER, SpyException.describe(error), null);
            } else {
                toast("check", Hud.OWNED, done, null);
                scanTicks = 99;
            }
        }));
    }

    /** Opens the feed of a camera you hijacked or a MinePro you tapped. */
    public static void watch(SpyTarget target, @Nullable net.minecraft.client.gui.screen.Screen parent) {
        MinecraftClient client = MinecraftClient.getInstance();
        TechDevice device = target.device();
        if (target.camera()) {
            client.setScreen(new HijackFeedScreen(parent, device, target.access()));
        } else if (target.minePro()) {
            client.setScreen(new PetFeedScreen(parent, new ArrayList<>(List.of(device)), 0));
        }
    }

    static void started(JsonObject json) {
        jobId = json.get("id").getAsString();
        jobAction = json.get("action").getAsString();
        jobTicks = json.get("ticks").getAsInt();
        jobFirewall = json.get("firewall").getAsBoolean();
        jobVia = json.has("via") && json.get("via").getAsBoolean();
        jobStartedAt = System.currentTimeMillis();
        HackFx.started();
        jobHeld = false;
        MinecraftClient.getInstance().getSoundManager().play(
                PositionedSoundInstance.master(SoundEvents.BLOCK_NOTE_BLOCK_BIT.value(), 0.8f, 0.5f));
    }

    static void done(JsonObject json) {
        jobId = null;
        HackFx.ended(true);
        jobHeld = false;
        String action = json.get("action").getAsString();
        SpyTarget target = SpyTarget.of(json.getAsJsonObject("target"));
        MinecraftClient client = MinecraftClient.getInstance();
        client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, 1.4f, 0.7f));
        toast("check", Hud.OWNED, Text.translatable("spytech.toast.done." + action),
                Text.translatable("spytech.toast.done_detail." + action, target.name()));
        scanTicks = 99;
        // Hopping from camera to camera: the hijacked feed moves on to the new camera.
        if (target.camera() && action.equals("hijack") && client.currentScreen instanceof HijackFeedScreen feed) {
            feed.hop(target);
        }
    }

    /** Something you set to self-destruct went off. */
    static void boom(JsonObject json) {
        boolean fizzled = json.has("fizzled") && json.get("fizzled").getAsBoolean();
        if (json.has("defused") && json.get("defused").getAsBoolean()) {
            toast("shield", Hud.WARN, Text.translatable("spytech.toast.defused"), Text.literal(json.get("name").getAsString()));
            scanTicks = 99;
            return;
        }
        toast(fizzled ? "cross" : "warn", fizzled ? Hud.MUTED : Hud.DANGER,
                Text.translatable(fizzled ? "spytech.toast.fizzled" : "spytech.toast.boom"),
                Text.literal(json.get("name").getAsString()));
        scanTicks = 99;
    }

    static void failed(JsonObject json) {
        jobId = null;
        HackFx.ended(false);
        jobHeld = false;
        String reason = json.get("reason").getAsString();
        MinecraftClient.getInstance().getSoundManager().play(
                PositionedSoundInstance.master(SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), 0.5f, 0.8f));
        if (reason.equals("firewall")) {
            toast("shield", Hud.WARN, Text.translatable("spytech.toast.blocked"), Text.translatable("spytech.error.firewall"));
            return;
        }
        toast("cross", Hud.DANGER, Text.translatable("spytech.toast.lost"), Text.translatable("spytech.error." + reason));
    }

    static void toast(String icon, int color, Text title, @Nullable Text detail) {
        toastIcon = icon;
        toastColor = color;
        toastTitle = title;
        toastDetail = detail;
        toastAt = System.currentTimeMillis();
    }

    private static void message(Text text) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player != null) {
            client.player.sendMessage(text, true);
        }
    }

    /** For the demo: the targets as if a scan had just found them. */
    public static void setTargets(List<SpyTarget> found) {
        targets.clear();
        targets.addAll(found);
    }
}
