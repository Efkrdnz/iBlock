package io.github.efkrdnz.spytech.client;

import io.github.efkrdnz.blockphone.client.api.PhoneApps;
import io.github.efkrdnz.spytech.SpyTech;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.text.Text;

public class SpyTechClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        SpyClient.init();
        Projection.register();
        HackMode.register();
        HackOverlay.register();
        HackFx.register();
        // GhostNet joins the phone's home screen through Minephone's app API.
        PhoneApps.builder(SpyClient.APP, Text.translatable("app.spytech.ghostnet"),
                        SpyTech.id("textures/gui/app/ghostnet.png"))
                .screen(GhostNetScreen::new)
                .badge(SpyClient::unseen)
                .notifications()
                .available(SpyClient::jailbroken)
                .register();
        // Until the phone is jailbroken it only gets GhostNet's defences.
        PhoneApps.builder(SpyClient.SECURITY_APP, Text.translatable("app.spytech.security"),
                        SpyTech.id("textures/gui/app/security.png"))
                .screen(GhostNetScreen::security)
                .badge(SpyClient::unseen)
                .notifications()
                .available(() -> !SpyClient.jailbroken())
                .register();
    }
}
