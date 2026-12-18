package io.github.efkrdnz.blocknpc;

import io.github.efkrdnz.blocknpc.net.NpcPayloads;
import io.github.efkrdnz.blocknpc.server.NpcCommands;
import io.github.efkrdnz.blocknpc.server.NpcServer;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** NPCs with a phone, controlled with {@code /npc}. On the phone they are people like any player. */
public class BlockNpc implements ModInitializer {
    public static final String MOD_ID = "blocknpc";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    /** Made with {@code /npc spawn} only: without its entry in NpcData an NPC is nobody. */
    public static final EntityType<NpcEntity> NPC = Registry.register(Registries.ENTITY_TYPE, id("npc"),
            EntityType.Builder.create(NpcEntity::new, SpawnGroup.MISC).dimensions(0.6F, 1.8F).eyeHeight(1.62F)
                    .maxTrackingRange(10).trackingTickInterval(2).disableSummon().build());

    public static Identifier id(String path) {
        return Identifier.of(MOD_ID, path);
    }

    @Override
    public void onInitialize() {
        FabricDefaultAttributeRegistry.register(NPC, NpcEntity.attributes());
        NpcPayloads.register();
        NpcServer.register();
        NpcCommands.register();
    }
}
