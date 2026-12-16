package io.github.efkrdnz.blocktech.block;

import io.github.efkrdnz.blocktech.server.TechData;
import net.minecraft.block.BlockState;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

/** What camera and printer blocks share: they belong to whoever placed them and are listed on their phone. */
public final class Devices {
    private Devices() {
    }

    static void placed(World world, BlockPos pos, @Nullable LivingEntity placer, TechData.Type type) {
        if (!(world instanceof ServerWorld server) || !(placer instanceof PlayerEntity player)
                || !(world.getBlockEntity(pos) instanceof DeviceBlockEntity device)) {
            return;
        }
        String name = claim(server, pos, player.getUuid(), type);
        player.sendMessage(Text.translatable("tech.blocktech.placed", name), true);
    }

    /**
     * Makes the device at this position the owner's: names it and lists it on their phone.
     * Returns the name. Placing the block does this; public for tests and tools.
     */
    public static String claim(ServerWorld server, BlockPos pos, java.util.UUID owner, TechData.Type type) {
        TechData data = TechData.get(server.getServer());
        String name = data.nextName(owner, type);
        if (server.getBlockEntity(pos) instanceof DeviceBlockEntity device) {
            device.setOwner(owner);
            device.setName(name);
        }
        data.add(server, pos, type, owner, name);
        return name;
    }

    static void removed(BlockState state, World world, BlockPos pos, BlockState newState) {
        if (!state.isOf(newState.getBlock()) && world instanceof ServerWorld server) {
            TechData.get(server.getServer()).remove(server, pos);
        }
    }

    /** Tells a player who isn't the owner whose device this is. Returns true if they are not the owner. */
    static boolean notYours(World world, BlockPos pos, PlayerEntity player) {
        if (world.isClient() || !(world.getBlockEntity(pos) instanceof DeviceBlockEntity device)) {
            return false;
        }
        if (device.owner() != null && !device.owner().equals(player.getUuid())) {
            String owner = world.getServer() == null ? "?" : TechData.get(world.getServer()).ownerName(device.owner());
            player.sendMessage(Text.translatable("tech.blocktech.not_yours", owner), true);
            return true;
        }
        return false;
    }
}
