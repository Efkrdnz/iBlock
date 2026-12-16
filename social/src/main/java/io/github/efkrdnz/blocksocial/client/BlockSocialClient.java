package io.github.efkrdnz.blocksocial.client;

import io.github.efkrdnz.blockphone.client.api.PhoneApps;
import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.api.PhoneTarget;
import io.github.efkrdnz.blockphone.client.gallery.ShareSheet;
import io.github.efkrdnz.blocksocial.client.messages.ContactsScreen;
import io.github.efkrdnz.blocksocial.client.messages.PlayerPickerScreen;
import io.github.efkrdnz.blocksocial.client.messages.SkyMessagesScreen;
import io.github.efkrdnz.blocksocial.BlockSocial;
import io.github.efkrdnz.blocksocial.client.blockgram.FeedScreen;
import io.github.efkrdnz.blocksocial.client.messages.MessagesScreen;
import io.github.efkrdnz.blocksocial.client.net.SocialClient;
import io.github.efkrdnz.blocksocial.client.web.WebHomeScreen;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.text.Text;

public class BlockSocialClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        SocialClient.init();
        ShareSheet.messages(PlayerPickerScreen::photo);
        io.github.efkrdnz.blocksocial.client.call.Calls.init();
        // The apps join the phone's home screen through BlockPhone's app API.
        PhoneApps.builder(BlockSocial.id("blockgram"), Text.translatable("app.blocksocial.blockgram"),
                        BlockSocial.id("textures/gui/app/blockgram.png"))
                .screen(FeedScreen::new)
                .notifications()
                .register();
        PhoneApps.builder(BlockSocial.id("messages"), Text.translatable("app.blocksocial.messages"),
                        BlockSocial.id("textures/gui/app/messages.png"))
                .screen(MessagesScreen::new)
                .screen(PhoneTarget.forOs(PhoneAppearance.SKY_OS), SkyMessagesScreen::new)
                .badge(() -> SocialClient.unread() + io.github.efkrdnz.blocksocial.client.api.MessageContacts.unread())
                .notifications()
                .register();
        PhoneApps.builder(BlockSocial.id("contacts"), Text.translatable("app.blocksocial.contacts"),
                        BlockSocial.id("textures/gui/app/contacts.png"))
                .screen(ContactsScreen::new)
                .register();
        PhoneApps.builder(BlockSocial.id("blockweb"), Text.translatable("app.blocksocial.blockweb"),
                        BlockSocial.id("textures/gui/app/blockweb.png"))
                .screen(WebHomeScreen::new)
                .register();
    }
}
