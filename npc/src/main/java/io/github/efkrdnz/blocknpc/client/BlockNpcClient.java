package io.github.efkrdnz.blocknpc.client;

import io.github.efkrdnz.blocknpc.BlockNpc;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;

public class BlockNpcClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(BlockNpc.NPC, NpcRenderer::new);
        NpcCamera.init();
    }
}
