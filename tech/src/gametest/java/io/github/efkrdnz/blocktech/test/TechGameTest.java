package io.github.efkrdnz.blocktech.test;

import com.google.gson.JsonObject;
import com.mojang.authlib.GameProfile;
import io.github.efkrdnz.blocktech.block.CameraMount;
import io.github.efkrdnz.blocktech.block.Devices;
import io.github.efkrdnz.blocktech.block.PrinterBlock;
import io.github.efkrdnz.blocktech.block.PrinterBlockEntity;
import io.github.efkrdnz.blocktech.block.SecurityCameraBlock;
import io.github.efkrdnz.blocktech.block.SecurityCameraBlockEntity;
import io.github.efkrdnz.blocktech.block.TechBlocks;
import io.github.efkrdnz.blocktech.net.TechPayloads;
import io.github.efkrdnz.blocktech.server.MotionAlerts;
import io.github.efkrdnz.blocktech.server.TechData;
import io.github.efkrdnz.blocktech.server.TechServer;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.mob.ZombieEntity;
import net.minecraft.item.Items;
import net.minecraft.item.map.MapState;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;

/** Runs on a real server: ./gradlew :tech:runGametest */
public class TechGameTest implements FabricGameTest {
    private static FakePlayer player(TestContext ctx, String name) {
        return FakePlayer.get(ctx.getWorld(), new GameProfile(UUID.randomUUID(), name));
    }

    private static SecurityCameraBlockEntity camera(TestContext ctx, BlockPos relative, Direction facing, ServerPlayerEntity owner) {
        ctx.setBlockState(relative, TechBlocks.SECURITY_CAMERA.getDefaultState().with(SecurityCameraBlock.FACING, facing));
        BlockPos pos = ctx.getAbsolutePos(relative);
        Devices.claim(ctx.getWorld(), pos, owner.getUuid(), TechData.Type.CAMERA);
        return (SecurityCameraBlockEntity) ctx.getWorld().getBlockEntity(pos);
    }

    private static PrinterBlockEntity printer(TestContext ctx, BlockPos relative, ServerPlayerEntity owner) {
        ctx.setBlockState(relative, TechBlocks.PRINTER.getDefaultState().with(PrinterBlock.FACING, Direction.NORTH));
        BlockPos pos = ctx.getAbsolutePos(relative);
        Devices.claim(ctx.getWorld(), pos, owner.getUuid(), TechData.Type.PRINTER);
        return (PrinterBlockEntity) ctx.getWorld().getBlockEntity(pos);
    }

    private static String id(TestContext ctx, PrinterBlockEntity device) {
        return TechData.id(ctx.getWorld().getRegistryKey(), device.getPos());
    }

    private static byte[] tile(byte color) {
        byte[] colors = new byte[TechPayloads.TILE_BYTES];
        Arrays.fill(colors, color);
        return colors;
    }

    private static String refusal(Runnable action) {
        try {
            action.run();
            return "none";
        } catch (TechServer.Refused e) {
            return e.getMessage();
        }
    }

    private static JsonObject print(ServerPlayerEntity player, String printerId, int job, int cols, int rows) {
        JsonObject args = new JsonObject();
        args.addProperty("id", printerId);
        args.addProperty("job", job);
        args.addProperty("cols", cols);
        args.addProperty("rows", rows);
        TechServer.forgetCooldowns(player.getUuid());
        return TechServer.dispatch(player, "print", args);
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void wallCameraTurnsOnlyAlongTheWall(TestContext ctx) {
        SecurityCameraBlockEntity camera = camera(ctx, new BlockPos(1, 2, 1), Direction.NORTH, player(ctx, "Owner"));
        ctx.assertEquals(180f, camera.yaw(), "a new wall camera looks straight out of the wall");
        camera.aim(0, 0); // straight into the wall it hangs on
        float offset = Math.abs(MathHelper.wrapDegrees(camera.yaw() - 180));
        ctx.assertTrue(offset <= CameraMount.WALL_PAN + 0.01f, "it stops at the edge of its pan, not inside the wall: " + camera.yaw());
        camera.aim(200, -90);
        ctx.assertEquals(200f - 360f, camera.yaw(), "within the pan it goes where asked");
        ctx.assertEquals(CameraMount.minPitch(Direction.NORTH), camera.pitch(), "and tilts up only so far");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void ceilingAndFloorCamerasTurnAllTheWayRound(TestContext ctx) {
        ServerPlayerEntity owner = player(ctx, "Owner");
        SecurityCameraBlockEntity ceiling = camera(ctx, new BlockPos(1, 3, 1), Direction.DOWN, owner);
        ceiling.aim(135, -20);
        ctx.assertEquals(135f, ceiling.yaw(), "a ceiling camera turns any way");
        ctx.assertEquals(CameraMount.minPitch(Direction.DOWN), ceiling.pitch(), "but can't look up into the ceiling");
        SecurityCameraBlockEntity floor = camera(ctx, new BlockPos(3, 1, 3), Direction.UP, owner);
        floor.aim(-90, 80);
        ctx.assertEquals(-90f, floor.yaw(), "a floor camera turns any way");
        ctx.assertEquals(CameraMount.maxPitch(Direction.UP), floor.pitch(), "but can't look down into the floor");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void onlyTheOwnerCanTurnACamera(TestContext ctx) {
        ServerPlayerEntity owner = player(ctx, "Owner");
        ServerPlayerEntity stranger = player(ctx, "Stranger");
        SecurityCameraBlockEntity camera = camera(ctx, new BlockPos(1, 2, 1), Direction.EAST, owner);
        JsonObject args = new JsonObject();
        args.addProperty("id", TechData.id(ctx.getWorld().getRegistryKey(), camera.getPos()));
        args.addProperty("yaw", -60f);
        args.addProperty("pitch", 10f);
        TechServer.forgetCooldowns(stranger.getUuid());
        ctx.assertEquals("not_found", refusal(() -> TechServer.dispatch(stranger, "aim", args)), "a stranger can't");
        TechServer.forgetCooldowns(owner.getUuid());
        JsonObject result = TechServer.dispatch(owner, "aim", args);
        ctx.assertEquals(-60f, camera.yaw(), "the owner can");
        ctx.assertEquals(10f, result.get("pitch").getAsFloat(), "and the phone hears the new aim back");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void printingMakesMapsAndUsesPaperAndInk(TestContext ctx) {
        FakePlayer owner = player(ctx, "Owner");
        PrinterBlockEntity printer = printer(ctx, new BlockPos(2, 1, 2), owner);
        printer.addPaper(5);
        printer.addInk(1);
        byte color = (byte) (4 * 18 + 2); // a blue
        for (int i = 0; i < 4; i++) {
            TechServer.acceptTile(owner, 7, i, tile(color));
        }
        JsonObject result = print(owner, id(ctx, printer), 7, 2, 2);
        ctx.assertEquals(4, result.get("printed").getAsInt(), "a 2x2 poster is four maps");
        ctx.assertEquals(1, printer.paper(), "one paper per map");
        ctx.assertEquals(PrinterBlockEntity.INK_PER_ITEM - 4, printer.ink(), "one ink per map");
        ctx.runAtTick(5, () -> {
            List<ItemEntity> maps = ctx.getWorld().getEntitiesByClass(ItemEntity.class,
                    new Box(printer.getPos()).expand(2), item -> item.getStack().isOf(Items.FILLED_MAP));
            ctx.assertEquals(4, maps.size(), "four maps come out of the printer");
            MapState state = ctx.getWorld().getMapState(maps.get(0).getStack().get(DataComponentTypes.MAP_ID));
            ctx.assertTrue(state != null && state.locked, "the maps are locked pictures");
            ctx.assertEquals(color, state.colors[128 * 64 + 64], "showing the picture");
            ctx.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void printerRefusals(TestContext ctx) {
        FakePlayer owner = player(ctx, "Owner");
        FakePlayer stranger = player(ctx, "Stranger");
        PrinterBlockEntity printer = printer(ctx, new BlockPos(2, 1, 2), owner);
        String id = id(ctx, printer);
        byte good = (byte) (4 * 18 + 2);

        TechServer.acceptTile(owner, 1, 0, tile(good));
        ctx.assertEquals("no_paper", refusal(() -> print(owner, id, 1, 1, 1)), "no paper, no print");

        printer.addPaper(3);
        TechServer.acceptTile(owner, 2, 0, tile(good));
        ctx.assertEquals("no_ink", refusal(() -> print(owner, id, 2, 1, 1)), "no ink, no print");

        printer.addInk(1);
        TechServer.acceptTile(owner, 3, 0, tile((byte) 0));
        ctx.assertEquals("upload_missing", refusal(() -> print(owner, id, 3, 1, 1)), "transparent isn't a colour a print can have");

        TechServer.acceptTile(stranger, 4, 0, tile(good));
        ctx.assertEquals("not_found", refusal(() -> print(stranger, id, 4, 1, 1)), "only the owner prints on it");

        TechServer.acceptTile(owner, 5, 0, tile(good));
        ctx.assertEquals("upload_missing", refusal(() -> print(owner, id, 5, 2, 1)), "a 2x1 print needs both halves");
        ctx.assertEquals(3, printer.paper(), "nothing was used by the refusals");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void cameraSpotsMonstersInViewOnly(TestContext ctx) {
        FakePlayer owner = player(ctx, "Owner");
        SecurityCameraBlockEntity camera = camera(ctx, new BlockPos(1, 2, 4), Direction.EAST, owner);
        camera.aim(-90, 10); // east, a little down
        TechData.Device device = TechData.get(ctx.getWorld().getServer())
                .find(TechData.id(ctx.getWorld().getRegistryKey(), camera.getPos()));
        ctx.assertTrue(MotionAlerts.spot(ctx.getWorld(), camera, device) == null, "nothing to see yet");
        ZombieEntity behind = ctx.spawnEntity(EntityType.ZOMBIE, 0, 1, 4);
        behind.setAiDisabled(true);
        ctx.assertTrue(MotionAlerts.spot(ctx.getWorld(), camera, device) == null, "a zombie behind the camera isn't seen");
        ZombieEntity ahead = ctx.spawnEntity(EntityType.ZOMBIE, 6, 1, 4);
        ahead.setAiDisabled(true);
        ctx.assertTrue(MotionAlerts.spot(ctx.getWorld(), camera, device) == ahead, "a zombie in front is");
        ctx.setBlockState(new BlockPos(3, 2, 4), net.minecraft.block.Blocks.STONE.getDefaultState());
        ctx.setBlockState(new BlockPos(3, 1, 4), net.minecraft.block.Blocks.STONE.getDefaultState());
        ctx.assertTrue(MotionAlerts.spot(ctx.getWorld(), camera, device) == null, "but not through a wall");
        ctx.complete();
    }

    private static net.minecraft.entity.passive.WolfEntity tamedWolf(TestContext ctx, ServerPlayerEntity owner) {
        net.minecraft.entity.passive.WolfEntity wolf = ctx.spawnEntity(EntityType.WOLF, 2, 1, 2);
        wolf.setAiDisabled(true);
        wolf.setOwner(owner);
        wolf.setTamed(true, true);
        return wolf;
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void mineProStrapsToYourOwnPetOnly(TestContext ctx) {
        FakePlayer owner = player(ctx, "Owner");
        FakePlayer stranger = player(ctx, "Stranger");
        net.minecraft.entity.passive.WolfEntity wolf = tamedWolf(ctx, owner);
        TechData data = TechData.get(ctx.getWorld().getServer());

        net.minecraft.item.ItemStack theirs = new net.minecraft.item.ItemStack(TechBlocks.MINE_PRO);
        ctx.assertEquals(net.minecraft.util.ActionResult.FAIL,
                io.github.efkrdnz.blocktech.server.PetCams.attach(stranger, wolf, theirs), "not on someone else's dog");
        ctx.assertEquals(1, theirs.getCount(), "the stranger keeps their MinePro");

        net.minecraft.item.ItemStack mine = new net.minecraft.item.ItemStack(TechBlocks.MINE_PRO);
        ctx.assertEquals(net.minecraft.util.ActionResult.SUCCESS,
                io.github.efkrdnz.blocktech.server.PetCams.attach(owner, wolf, mine), "on your own dog, yes");
        ctx.assertTrue(mine.isEmpty(), "the MinePro moved from the hand to the dog");
        ctx.assertTrue(data.petCams.containsKey(wolf.getUuid()), "and the world remembers it");

        TechServer.forgetCooldowns(owner.getUuid());
        JsonObject devices = TechServer.dispatch(owner, "devices", new JsonObject());
        boolean listed = false;
        for (var entry : devices.getAsJsonArray("devices")) {
            JsonObject device = entry.getAsJsonObject();
            if (device.get("type").getAsString().equals("minepro")) {
                listed = device.get("entity").getAsInt() == wolf.getId() && device.get("online").getAsBoolean();
            }
        }
        ctx.assertTrue(listed, "the phone lists the dog's MinePro, ready to watch");

        io.github.efkrdnz.blocktech.server.PetCams.detach(owner, wolf);
        ctx.assertTrue(!data.petCams.containsKey(wolf.getUuid()), "taken off again");
        ctx.assertTrue(owner.getInventory().contains(new net.minecraft.item.ItemStack(TechBlocks.MINE_PRO)), "back in the inventory");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void mineProDropsWhenThePetDies(TestContext ctx) {
        FakePlayer owner = player(ctx, "Owner");
        net.minecraft.entity.passive.WolfEntity wolf = tamedWolf(ctx, owner);
        io.github.efkrdnz.blocktech.server.PetCams.attach(owner, wolf, new net.minecraft.item.ItemStack(TechBlocks.MINE_PRO));
        wolf.kill();
        ctx.runAtTick(3, () -> {
            ctx.assertTrue(!TechData.get(ctx.getWorld().getServer()).petCams.containsKey(wolf.getUuid()), "the camera is off the pet");
            List<ItemEntity> drops = ctx.getWorld().getEntitiesByClass(ItemEntity.class, new Box(wolf.getBlockPos()).expand(3),
                    item -> item.getStack().isOf(TechBlocks.MINE_PRO));
            ctx.assertEquals(1, drops.size(), "and lies on the ground to pick up");
            ctx.complete();
        });
    }
}
