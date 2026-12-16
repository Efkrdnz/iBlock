package io.github.efkrdnz.blocktech.client;

import io.github.efkrdnz.blocktech.BlockTech;
import io.github.efkrdnz.blocktech.block.TechBlocks;
import io.github.efkrdnz.blockphone.client.api.PhoneApps;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactories;
import net.minecraft.text.Text;

public class BlockTechClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        TechClient.init();
        ClientTickEvents.END_CLIENT_TICK.register(CameraFeed::tick);
        TechClientKeys.register();
        PetCamRenderer.register();
        ModelLoadingPlugin.register(context -> context.addModels(CameraHeadRenderer.HEAD_MODEL));
        BlockEntityRendererFactories.register(TechBlocks.SECURITY_CAMERA_ENTITY, CameraHeadRenderer::new);
        BlockRenderLayerMap.INSTANCE.putBlock(TechBlocks.SECURITY_CAMERA, RenderLayer.getCutout());
        BlockRenderLayerMap.INSTANCE.putBlock(TechBlocks.PRINTER, RenderLayer.getCutout());

        // Both apps join the phone's home screen through BlockPhone's app API.
        PhoneApps.builder(TechClient.CAMERAS_APP, Text.translatable("app.blocktech.cameras"),
                        BlockTech.id("textures/gui/app/cameras.png"))
                .screen(CamerasScreen::new)
                .badge(TechClient::unseenAlerts)
                .notifications()
                .register();
        PhoneApps.builder(TechClient.PRINT_APP, Text.translatable("app.blocktech.print"),
                        BlockTech.id("textures/gui/app/print.png"))
                .screen(PrintScreen::new)
                .register();
        PhoneApps.builder(TechClient.MINEPRO_APP, Text.translatable("app.blocktech.minepro"),
                        BlockTech.id("textures/gui/app/minepro.png"))
                .screen(MineProScreen::new)
                .notifications()
                .register();
    }
}
