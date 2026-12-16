package io.github.efkrdnz.blockbank.client;

import io.github.efkrdnz.blockbank.BlockBank;
import io.github.efkrdnz.blockbank.block.AtmBlock;
import io.github.efkrdnz.blockbank.pay.PhonePay;
import io.github.efkrdnz.blockphone.client.api.PhoneApps;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;

public class BlockBankClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        BankClient.init();
        PhonePay.clientBalance = BankClient::balance;
        AtmBlock.clientOpener = pos -> MinecraftClient.getInstance().setScreen(new AtmScreen(pos));
        // The app joins the phone's home screen through BlockPhone's app API.
        PhoneApps.builder(BankClient.APP, Text.translatable("app.blockbank.bank"),
                        BlockBank.id("textures/gui/app/bank.png"))
                .screen(BankScreen::new)
                .handheld(BankHandheldView::new)
                .notifications()
                .register();
    }
}
