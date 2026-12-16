package io.github.efkrdnz.blockcasino;

import io.github.efkrdnz.blockcasino.net.CasinoPayloads;
import io.github.efkrdnz.blockcasino.server.CasinoServer;
import net.fabricmc.api.ModInitializer;
import net.minecraft.util.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Common entrypoint of the casino add-on: network messages and the server that runs the games. */
public class BlockCasino implements ModInitializer {
    public static final String MOD_ID = "blockcasino";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public static Identifier id(String path) {
        return Identifier.of(MOD_ID, path);
    }

    @Override
    public void onInitialize() {
        CasinoPayloads.register();
        CasinoServer.register();
        LOGGER.info("BlockCasino initialized");
    }
}
