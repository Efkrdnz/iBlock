package io.github.efkrdnz.spytech.server;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.context.CommandContext;
import io.github.efkrdnz.blockphone.item.PhoneItems;
import io.github.efkrdnz.blocktech.block.DeviceBlockEntity;
import io.github.efkrdnz.blocktech.server.TechData;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.item.ItemStack;
import net.minecraft.network.packet.s2c.play.PlayerListS2CPacket;
import net.minecraft.network.packet.s2c.play.PlayerRemoveS2CPacket;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

/**
 * Things to hack when you play alone, for operators (or cheats on):
 * <ul>
 * <li>{@code /spytech dummy}: a made-up player holding a phone appears in front of you.</li>
 * <li>{@code /spytech dummy give}: the camera, printer or MinePro pet you look at now belongs to
 * a made-up owner, so you can hack it.</li>
 * <li>{@code /spytech dummy remove}: the made-up players go away.</li>
 * </ul>
 */
public final class SpyCommands {
    /** Who devices given away belong to. */
    public static final UUID DUMMY_OWNER = UUID.nameUUIDFromBytes("spytech-dummy-owner".getBytes(StandardCharsets.UTF_8));
    private static final List<FakePlayer> dummies = new ArrayList<>();
    /** Dummies made so far: each gets a new id, as a removed one can't come back. */
    private static int made;

    private SpyCommands() {
    }

    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> dispatcher.register(
                CommandManager.literal("spytech")
                        .requires(source -> source.hasPermissionLevel(2))
                        .then(CommandManager.literal("dummy")
                                .executes(SpyCommands::spawn)
                                .then(CommandManager.literal("give").executes(SpyCommands::give))
                                .then(CommandManager.literal("remove").executes(SpyCommands::remove)))));
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> dummies.clear());
    }

    /** A made-up player with a phone, three blocks in front of you, facing you. */
    private static int spawn(CommandContext<ServerCommandSource> ctx) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity you = ctx.getSource().getPlayerOrThrow();
        ServerWorld world = you.getServerWorld();
        int n = ++made;
        String name = n == 1 ? "Dummy" : "Dummy" + n;
        FakePlayer dummy = FakePlayer.get(world, new GameProfile(
                UUID.nameUUIDFromBytes(("spytech-dummy-" + n).getBytes(StandardCharsets.UTF_8)), name));
        Vec3d ahead = Vec3d.fromPolar(0, you.getYaw()).multiply(3);
        Vec3d at = you.getPos().add(ahead.x, 0, ahead.z);
        float yaw = you.getYaw() + 180;
        dummy.refreshPositionAndAngles(at.x, at.y, at.z, yaw, 0);
        dummy.setHeadYaw(yaw);
        dummy.setBodyYaw(yaw);
        dummy.equipStack(EquipmentSlot.MAINHAND, new ItemStack(PhoneItems.PHONE));
        world.getServer().getPlayerManager().sendToAll(PlayerListS2CPacket.entryFromPlayer(List.of(dummy)));
        world.spawnEntity(dummy);
        SpyServer.addTestPlayer(dummy);
        TechData.get(world.getServer()).playerNames.put(dummy.getUuid(), name);
        dummies.add(dummy);
        ctx.getSource().sendFeedback(() -> Text.translatable("command.spytech.dummy.spawned", name), false);
        return 1;
    }

    private static int remove(CommandContext<ServerCommandSource> ctx) {
        int count = dummies.size();
        for (FakePlayer dummy : dummies) {
            dummy.discard();
            SpyServer.removeTestPlayer(dummy);
            ctx.getSource().getServer().getPlayerManager().sendToAll(new PlayerRemoveS2CPacket(List.of(dummy.getUuid())));
        }
        dummies.clear();
        ctx.getSource().sendFeedback(() -> Text.translatable("command.spytech.dummy.removed", count), false);
        return count;
    }

    /** The device or MinePro pet you look at goes to the made-up owner. */
    private static int give(CommandContext<ServerCommandSource> ctx) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity you = ctx.getSource().getPlayerOrThrow();
        ServerWorld world = you.getServerWorld();
        TechData data = TechData.get(world.getServer());
        data.playerNames.put(DUMMY_OWNER, "Dummy");
        double reach = 8;
        Vec3d eye = you.getEyePos();
        Vec3d end = eye.add(you.getRotationVec(1).multiply(reach));

        // A pet with a MinePro, if one is in the way first.
        HitResult block = you.raycast(reach, 0, false);
        double blockDistance = block.getType() == HitResult.Type.MISS ? reach * reach : block.getPos().squaredDistanceTo(eye);
        EntityHitResult entityHit = ProjectileUtil.raycast(you, eye, end, new Box(eye, end).expand(1),
                e -> data.petCams.containsKey(e.getUuid()), blockDistance);
        if (entityHit != null) {
            Entity pet = entityHit.getEntity();
            TechData.PetCam cam = data.petCams.get(pet.getUuid());
            data.petCams.put(pet.getUuid(), new TechData.PetCam(DUMMY_OWNER, cam.name));
            data.markDirty();
            ctx.getSource().sendFeedback(() -> Text.translatable("command.spytech.dummy.given", cam.name), false);
            return 1;
        }
        if (block instanceof BlockHitResult hit && block.getType() == HitResult.Type.BLOCK) {
            BlockPos pos = hit.getBlockPos();
            TechData.Device device = data.find(TechData.id(world.getRegistryKey(), pos));
            if (device != null) {
                String name = device.name;
                data.remove(world, pos);
                data.add(world, pos, device.type, DUMMY_OWNER, name);
                if (world.getBlockEntity(pos) instanceof DeviceBlockEntity entity) {
                    entity.setOwner(DUMMY_OWNER);
                    entity.markDirty();
                }
                ctx.getSource().sendFeedback(() -> Text.translatable("command.spytech.dummy.given", name), false);
                return 1;
            }
        }
        ctx.getSource().sendError(Text.translatable("command.spytech.dummy.nothing"));
        return 0;
    }
}
