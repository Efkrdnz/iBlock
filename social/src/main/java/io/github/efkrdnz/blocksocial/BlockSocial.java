package io.github.efkrdnz.blocksocial;

import io.github.efkrdnz.blocksocial.net.SocialPayloads;
import io.github.efkrdnz.blocksocial.server.SocialServer;
import net.fabricmc.api.ModInitializer;
import net.minecraft.util.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Common entrypoint of the social add-on: registers the network messages and the world-saved server side. */
public class BlockSocial implements ModInitializer {
    public static final String MOD_ID = "blocksocial";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public static Identifier id(String path) {
        return Identifier.of(MOD_ID, path);
    }

    @Override
    public void onInitialize() {
        SocialPayloads.register();
        SocialServer.register();
        LOGGER.info("BlockSocial initialized");
    }
}
