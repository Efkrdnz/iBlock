package io.github.efkrdnz.blockbank;

import io.github.efkrdnz.blockbank.block.BankBlocks;
import io.github.efkrdnz.blockbank.net.BankPayloads;
import io.github.efkrdnz.blockbank.server.BankCommands;
import io.github.efkrdnz.blockbank.server.BankServer;
import net.fabricmc.api.ModInitializer;
import net.minecraft.util.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Common entrypoint of the bank add-on: the ATM block, network messages, the world-saved accounts and commands. */
public class BlockBank implements ModInitializer {
    public static final String MOD_ID = "blockbank";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public static Identifier id(String path) {
        return Identifier.of(MOD_ID, path);
    }

    @Override
    public void onInitialize() {
        BankBlocks.register();
        BankPayloads.register();
        BankServer.register();
        BankCommands.register();
        LOGGER.info("BlockBank initialized");
    }
}
