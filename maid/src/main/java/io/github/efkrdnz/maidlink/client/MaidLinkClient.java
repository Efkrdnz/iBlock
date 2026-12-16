package io.github.efkrdnz.maidlink.client;

import io.github.efkrdnz.blockphone.client.api.PhoneApps;
import io.github.efkrdnz.maidlink.MaidLink;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

/** The MaidLink app on the phone: your maids, their chats, video calls and the AI settings. */
public class MaidLinkClient implements ClientModInitializer {
    public static final Identifier APP_ID = MaidLink.id("maidlink");
    /** The app's colour: a maid's dress. */
    public static final int ACCENT = 0xFFD14A6E;

    @Override
    public void onInitializeClient() {
        MaidNet.register();
        // Maids are contacts in BlockSocial's Messages app: texted and called like players.
        io.github.efkrdnz.maidlink.client.messages.MaidMessages.register();
        io.github.efkrdnz.maidlink.client.messages.MaidPhoneCalls.register();
        PhoneApps.builder(APP_ID, Text.translatable("app.maidlink.maidlink"), MaidLink.id("textures/gui/app/maidlink.png"))
                .screen(MaidListScreen::new)
                .badge(() -> 0)
                .notifications()
                .settings(MaidSettingsScreen::new)
                .register();
    }

    /** Texting a maid: her chat in the Messages app. */
    public static Screen textScreen(Screen parent, MaidEntry maid) {
        return io.github.efkrdnz.maidlink.client.messages.MaidMessages.screen(parent, maid);
    }

    /** The app that shows her messages in notifications: Messages, where her chat is. */
    static Identifier notificationApp() {
        return Identifier.of("blocksocial", "messages");
    }
}
