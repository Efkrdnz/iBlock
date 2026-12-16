package io.github.efkrdnz.blocktech;

import io.github.efkrdnz.blocktech.block.TechBlocks;
import io.github.efkrdnz.blocktech.net.TechPayloads;
import io.github.efkrdnz.blocktech.server.MotionAlerts;
import io.github.efkrdnz.blocktech.server.TechServer;
import net.fabricmc.api.ModInitializer;
import net.minecraft.util.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Common entrypoint of the hardware add-on: cameras, printers, their network messages and the device list. */
public class BlockTech implements ModInitializer {
    public static final String MOD_ID = "blocktech";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    /** Set by the client: whether the entity with this network id wears a MinePro. */
    public static java.util.function.IntPredicate clientPetCams = id -> false;

    public static Identifier id(String path) {
        return Identifier.of(MOD_ID, path);
    }

    @Override
    public void onInitialize() {
        TechBlocks.register();
        TechPayloads.register();
        TechServer.register();
        MotionAlerts.register();
        io.github.efkrdnz.blocktech.server.PetCams.register();
        LOGGER.info("BlockTech initialized");
    }
}
