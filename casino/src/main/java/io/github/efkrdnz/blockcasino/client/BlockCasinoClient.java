package io.github.efkrdnz.blockcasino.client;

import io.github.efkrdnz.blockcasino.BlockCasino;
import io.github.efkrdnz.blockphone.client.api.PhoneApps;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.text.Text;

public class BlockCasinoClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        CasinoClient.init();
        // The app joins the phone's home screen through BlockPhone's app API.
        PhoneApps.builder(CasinoClient.APP, Text.translatable("app.blockcasino.casino"),
                        BlockCasino.id("textures/gui/app/casino.png"))
                .screen(CasinoScreen::new)
                .handheld(CasinoHandheldView::new)
                .notifications()
                .badge(() -> CasinoClient.invites().size())
                .register();
    }
}
