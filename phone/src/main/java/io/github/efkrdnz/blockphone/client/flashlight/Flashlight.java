package io.github.efkrdnz.blockphone.client.flashlight;

import io.github.efkrdnz.blockphone.item.PhoneItems;
import io.github.efkrdnz.blockphone.light.PhoneLights;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.LightType;

/**
 * The phone's light, as the player sees it: the Flashlight app's switch, the light the camera
 * keeps on while filming, and the camera's flash. The server does the lighting
 * ({@link PhoneLights}), so it needs BlockPhone too.
 */
public final class Flashlight {
    /** Below this light level the camera's automatic flash fires. */
    public static final int DARK = 7;

    private static boolean on;
    /** On while the camera films with its light. */
    private static boolean videoLight;
    private static boolean sent;

    private Flashlight() {
    }

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(Flashlight::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            on = false;
            videoLight = false;
            sent = false;
        });
    }

    /** Whether the server can light things for the phone (it has BlockPhone). */
    public static boolean available() {
        return MinecraftClient.getInstance().getNetworkHandler() != null && ClientPlayNetworking.canSend(PhoneLights.SetLight.ID);
    }

    public static boolean isOn() {
        return on;
    }

    /** Whether the phone is lighting things right now, by the switch or for the camera. */
    public static boolean shining() {
        return on || videoLight;
    }

    public static void setOn(boolean value) {
        if (value == on) {
            return;
        }
        on = value;
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player != null) {
            client.player.playSound(SoundEvents.BLOCK_LEVER_CLICK, 0.3F, value ? 1.6F : 1.3F);
        }
        send(0);
    }

    public static void toggle() {
        setOn(!on);
    }

    /** Keeps the light on while the camera films (on top of the switch). */
    public static void setVideoLight(boolean value) {
        if (value != videoLight) {
            videoLight = value;
            send(0);
        }
    }

    /** Fires the camera's flash for {@code ticks} ticks. */
    public static void flash(int ticks) {
        send(ticks);
    }

    private static void send(int flashTicks) {
        boolean torch = on || videoLight;
        if (available() && (torch != sent || flashTicks > 0)) {
            ClientPlayNetworking.send(new PhoneLights.SetLight(torch, flashTicks));
            sent = torch;
        }
    }

    private static void tick(MinecraftClient client) {
        ClientPlayerEntity player = client.player;
        if (on && player != null && !player.getInventory().contains(stack -> stack.isOf(PhoneItems.PHONE))) {
            setOn(false); // The phone was dropped or put away in a chest.
        }
    }

    /**
     * Whether it is dark where the player is, for the automatic flash: neither blocks nor the
     * sky (at this time of day and weather) light it much.
     */
    public static boolean isDark() {
        MinecraftClient client = MinecraftClient.getInstance();
        ClientWorld world = client.world;
        if (world == null || client.player == null) {
            return false;
        }
        BlockPos pos = BlockPos.ofFloored(client.player.getEyePos());
        int block = world.getLightLevel(LightType.BLOCK, pos);
        float sky = world.getLightLevel(LightType.SKY, pos) * world.getSkyBrightness(1.0F);
        if (!world.getDimension().hasSkyLight()) {
            sky = 0;
        }
        return Math.max(block, sky) < DARK;
    }

    /** Light level at the player's head from blocks, to see when the flash has arrived. */
    public static int blockLightAtHead() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null || client.player == null) {
            return 0;
        }
        return client.world.getLightLevel(LightType.BLOCK, BlockPos.ofFloored(client.player.getEyePos()));
    }
}
