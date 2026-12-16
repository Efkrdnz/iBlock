package io.github.efkrdnz.maidlink;

import io.github.efkrdnz.maidlink.net.MaidPayloads;
import io.github.efkrdnz.maidlink.server.MaidServer;
import net.fabricmc.api.ModInitializer;
import net.minecraft.util.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * MaidLink: the server side. Answers the phone app's questions about the player's Touhou
 * Little Maid maids (where they are, what they carry, what's around them) and does what the
 * app asks of them (show what they say, sit down, stand up). The AI itself runs on each
 * player's own computer, with their own key; the server never sees it.
 */
public class MaidLink implements ModInitializer {
    public static final String MOD_ID = "maidlink";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public static Identifier id(String path) {
        return Identifier.of(MOD_ID, path);
    }

    @Override
    public void onInitialize() {
        MaidPayloads.register();
        MaidServer.register();
    }
}
