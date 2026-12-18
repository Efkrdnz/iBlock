package io.github.efkrdnz.blockphone;

import io.github.efkrdnz.blockphone.item.PhoneItems;
import io.github.efkrdnz.blockphone.item.StarterPhone;
import io.github.efkrdnz.blockphone.light.PhoneLights;
import io.github.efkrdnz.blockphone.net.NotePayloads;
import net.fabricmc.api.ModInitializer;
import net.minecraft.util.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Common (client + server) entrypoint of the phone mod. */
public class BlockPhone implements ModInitializer {
    public static final String MOD_ID = "blockphone";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public static Identifier id(String path) {
        return Identifier.of(MOD_ID, path);
    }

    @Override
    public void onInitialize() {
        PhoneItems.register();
        StarterPhone.register();
        NotePayloads.register();
        io.github.efkrdnz.blockphone.chess.ChessServer.register();
        io.github.efkrdnz.blockphone.net.NearbyPhotos.register();
        PhoneLights.register();
        io.github.efkrdnz.blockphone.net.PhoneUpPayloads.register();
        LOGGER.info("BlockPhone initialized");
    }
}
