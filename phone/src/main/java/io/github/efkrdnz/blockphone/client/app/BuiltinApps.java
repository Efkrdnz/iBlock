package io.github.efkrdnz.blockphone.client.app;

import io.github.efkrdnz.blockphone.BlockPhone;
import io.github.efkrdnz.blockphone.client.api.PhoneApp;
import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.api.PhoneApps;
import io.github.efkrdnz.blockphone.client.browser.BrowserApp;
import io.github.efkrdnz.blockphone.client.camera.CameraHandheldView;
import io.github.efkrdnz.blockphone.client.camera.CameraScreen;
import io.github.efkrdnz.blockphone.client.flashlight.FlashlightHandheldView;
import io.github.efkrdnz.blockphone.client.flashlight.FlashlightScreen;
import io.github.efkrdnz.blockphone.client.games.ArcadeApps;
import io.github.efkrdnz.blockphone.client.paint.PaintHomeScreen;
import io.github.efkrdnz.blockphone.client.gallery.GalleryScreen;
import io.github.efkrdnz.blockphone.client.handheld.GalleryHandheldView;
import io.github.efkrdnz.blockphone.client.handheld.HandCursor;
import io.github.efkrdnz.blockphone.client.handheld.MinimapView;
import io.github.efkrdnz.blockphone.client.maps.MapScreen;
import io.github.efkrdnz.blockphone.client.notes.NotesHandheldView;
import io.github.efkrdnz.blockphone.client.notes.NotesScreen;
import io.github.efkrdnz.blockphone.client.settings.SettingsScreen;
import io.github.efkrdnz.blockphone.client.spotify.SpotifyApp;
import io.github.efkrdnz.blockphone.client.store.StoreScreen;
import java.util.function.Function;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

/** The apps that ship with the phone. */
public final class BuiltinApps {
    private BuiltinApps() {
    }

    public static void register() {
        PhoneApps.register(BlockPhone.id("camera"), Text.translatable("app.blockphone.camera"), icon("camera"),
                CameraScreen::new, CameraHandheldView::new);
        PhoneApps.register(BlockPhone.id("gallery"), Text.translatable("app.blockphone.gallery"), icon("gallery"),
                // A Sky pointer can use the full grid, including video and screenshot tabs, in hand.
                // Keyboard navigation retains the dedicated Left/Right photo viewer.
                GalleryScreen::new, () -> PhoneAppearance.modern() && HandCursor.dispatching()
                        ? null : new GalleryHandheldView());
        PhoneApps.builder(BlockPhone.id("notes"), Text.translatable("app.blockphone.notes"), icon("notes"))
                .screen(NotesScreen::new)
                .handheld(NotesHandheldView::new)
                .register();
        PhoneApps.register(BlockPhone.id("maps"), Text.translatable("app.blockphone.maps"), icon("maps"),
                MapScreen::new, MinimapView::new);
        BrowserApp.register(icon("browser"));
        PhoneApps.register(BlockPhone.id("flashlight"), Text.translatable("app.blockphone.flashlight"), icon("flashlight"),
                FlashlightScreen::new, FlashlightHandheldView::new);
        PhoneApps.builder(BlockPhone.id("paint"), Text.translatable("app.blockphone.paint"), icon("paint"))
                .screen(PaintHomeScreen::new)
                .register();
        ArcadeApps.register();
        SpotifyApp.register(icon("spotify"));
        fixed("settings", SettingsScreen::new);
        fixed("store", StoreScreen::new);
    }

    /** An app that always stays on the home screen. */
    private static void fixed(String name, Function<Screen, Screen> factory) {
        Identifier id = BlockPhone.id(name);
        Text title = Text.translatable("app.blockphone." + name);
        PhoneApps.register(new PhoneApp() {
            @Override
            public Identifier id() {
                return id;
            }

            @Override
            public Text name() {
                return title;
            }

            @Override
            public Identifier icon() {
                return BuiltinApps.icon(name);
            }

            @Override
            public Screen open(Screen home) {
                return factory.apply(home);
            }

            @Override
            public boolean removable() {
                return false;
            }
        });
    }

    private static Identifier icon(String name) {
        return BlockPhone.id("textures/gui/app/" + name + ".png");
    }
}
