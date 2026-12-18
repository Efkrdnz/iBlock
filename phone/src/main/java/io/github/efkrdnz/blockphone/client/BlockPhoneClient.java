package io.github.efkrdnz.blockphone.client;

import io.github.efkrdnz.blockphone.client.app.BuiltinApps;
import io.github.efkrdnz.blockphone.client.api.PhoneLens;
import io.github.efkrdnz.blockphone.client.camera.CameraMode;
import io.github.efkrdnz.blockphone.client.flashlight.Flashlight;
import io.github.efkrdnz.blockphone.client.handheld.HandheldPhone;
import io.github.efkrdnz.blockphone.client.maps.MapTerrain;
import io.github.efkrdnz.blockphone.client.maps.Places;
import io.github.efkrdnz.blockphone.client.photo.PhotoTextures;
import io.github.efkrdnz.blockphone.client.screen.PhoneHomeScreen;
import io.github.efkrdnz.blockphone.item.PhoneItem;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;

public class BlockPhoneClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        BuiltinApps.register();
        io.github.efkrdnz.blockphone.client.games.ChessGame.register();
        io.github.efkrdnz.blockphone.client.games.ChessInvite.register();
        io.github.efkrdnz.blockphone.client.gallery.NearbyClient.init();
        // Right-click with the phone opens it full screen.
        PhoneItem.clientOpener = BlockPhoneClient::openPhone;
        PhoneLens.init();
        io.github.efkrdnz.blockphone.client.api.RemoteLens.init();
        CameraMode.init();
        Flashlight.init();
        HandheldPhone.init();
        io.github.efkrdnz.blockphone.client.handheld.OtherPhones.init();
        io.github.efkrdnz.blockphone.client.api.PhoneAim.init();
        ClientChunkEvents.CHUNK_LOAD.register((world, chunk) -> MapTerrain.chunkLoaded(world, chunk.getPos()));
        ClientTickEvents.END_CLIENT_TICK.register(MapTerrain::tick);
        ClientTickEvents.END_CLIENT_TICK.register(client -> io.github.efkrdnz.blockphone.client.api.PhoneRingtones.tick());
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> MapTerrain.shutdown());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(() -> {
            PhotoTextures.clear();
            MapTerrain.clear();
            Places.unload();
        }));
    }

    public static void openPhone() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.currentScreen == null) {
            PhoneHomeScreen home = new PhoneHomeScreen();
            Screen app = HandheldPhone.fullScreenFor(home);
            client.setScreen(app != null ? app : home);
        }
    }
}
