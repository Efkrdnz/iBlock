package io.github.efkrdnz.spytech;

import io.github.efkrdnz.blocktech.TechHooks;
import io.github.efkrdnz.spytech.item.SpyItems;
import io.github.efkrdnz.spytech.net.SpyPayloads;
import io.github.efkrdnz.spytech.server.Firewall;
import io.github.efkrdnz.spytech.server.Hacks;
import io.github.efkrdnz.spytech.server.Sabotage;
import io.github.efkrdnz.spytech.server.SpyConfig;
import io.github.efkrdnz.spytech.server.SpyServer;
import io.github.efkrdnz.spytech.server.Strikes;
import net.fabricmc.api.ModInitializer;
import net.minecraft.util.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Common entrypoint of the spy add-on: the chips, the network messages and the hacks. */
public class SpyTech implements ModInitializer {
    public static final String MOD_ID = "spytech";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public static Identifier id(String path) {
        return Identifier.of(MOD_ID, path);
    }

    @Override
    public void onInitialize() {
        SpyConfig.load();
        SpyItems.register();
        SpyPayloads.register();
        SpyServer.register();
        io.github.efkrdnz.spytech.server.Jailbreak.register();
        Hacks.register();
        io.github.efkrdnz.spytech.server.Doors.register();
        io.github.efkrdnz.spytech.server.SpyCommands.register();
        Strikes.register();
        Sabotage.register();
        Firewall.register();
        // A hijacked camera can be turned by its hijacker; a jammed one sends no alerts.
        TechHooks.canAim = (player, device) -> Hacks.hasAccess(player.getUuid(), device.id());
        TechHooks.alertsMuted = Hacks::jammed;
        LOGGER.info("Spy Tech initialized");
    }
}
