package io.github.efkrdnz.spytech.demo;

import com.mojang.authlib.GameProfile;
import io.github.efkrdnz.blocktech.block.Devices;
import io.github.efkrdnz.blocktech.block.PrinterBlock;
import io.github.efkrdnz.blocktech.block.PrinterBlockEntity;
import io.github.efkrdnz.blocktech.block.SecurityCameraBlock;
import io.github.efkrdnz.blocktech.block.TechBlocks;
import io.github.efkrdnz.blocktech.client.CameraFeedScreen;
import io.github.efkrdnz.blocktech.server.PetCams;
import io.github.efkrdnz.blocktech.server.TechData;
import io.github.efkrdnz.blockphone.item.PhoneItems;
import io.github.efkrdnz.spytech.client.EyesScreen;
import io.github.efkrdnz.spytech.client.FirewallScreen;
import io.github.efkrdnz.spytech.client.SpyClient;
import io.github.efkrdnz.spytech.client.GhostNetScreen;
import io.github.efkrdnz.spytech.client.HackMode;
import io.github.efkrdnz.spytech.client.SatelliteScreen;
import io.github.efkrdnz.spytech.client.SpyTarget;
import io.github.efkrdnz.spytech.client.Tracking;
import io.github.efkrdnz.spytech.item.SpyItems;
import io.github.efkrdnz.spytech.server.Hacks;
import io.github.efkrdnz.spytech.server.SpyServer;
import io.github.efkrdnz.spytech.server.Sabotage;
import io.github.efkrdnz.spytech.server.Strikes;
import io.github.efkrdnz.spytech.server.Targets;
import java.util.List;
import java.util.UUID;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.passive.WolfEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.network.packet.s2c.play.PlayerListS2CPacket;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.resource.DataConfiguration;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameMode;
import net.minecraft.world.GameRules;
import net.minecraft.world.gen.GeneratorOptions;
import net.minecraft.world.gen.WorldPresets;
import net.minecraft.world.level.LevelInfo;
import org.jetbrains.annotations.Nullable;

/**
 * Development only: a scripted tour of Spy Tech that saves screenshots, then quits. Another
 * player, Alex, owns a camera, a printer and a dog with a MinePro; you hack them all, then
 * Alex hacks you back.
 */
public class SpyDemo implements ClientModInitializer {
    private static final String WORLD = "SpyDemo" + System.currentTimeMillis();
    private boolean started;
    private int tick = -1;
    private BlockPos origin;
    private BlockPos cameraPos;
    private BlockPos doorPos;
    private BlockPos printerPos;
    private FakePlayer alex;

    @Override
    public void onInitializeClient() {
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if ((screen instanceof TitleScreen || screen instanceof AccessibilityOnboardingScreen) && !started) {
                started = true;
                client.options.onboardAccessibility = false;
                client.options.pauseOnLostFocus = false;
                LevelInfo info = new LevelInfo(WORLD, GameMode.CREATIVE, false, Difficulty.PEACEFUL, true,
                        new GameRules(), DataConfiguration.SAFE_MODE);
                client.createIntegratedServerLoader().createAndStart(WORLD, info, new GeneratorOptions(42L, false, false),
                        registries -> registries.get(RegistryKeys.WORLD_PRESET).getOrThrow(WorldPresets.FLAT)
                                .createDimensionsRegistryHolder(),
                        new TitleScreen());
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private void tick(MinecraftClient client) {
        if (client.player == null || client.getServer() == null) {
            return;
        }
        tick++;
        client.getToastManager().clear();
        MinecraftServer server = client.getServer();
        UUID self = client.player.getUuid();
        if (tick > 2275 && client.currentScreen instanceof FirewallScreen game) {
            game.demoBlunder();
        }
        if (tick > 1505 && tick < 2265 && client.currentScreen instanceof FirewallScreen game) {
            autoplay(client, game, tick);
        }
        switch (tick) {
            case 30 -> client.getTutorialManager().setStep(net.minecraft.client.tutorial.TutorialStep.NONE);
            case 40 -> server.execute(() -> setUpWorld(server, self));
            // Before the jailbreak the phone has Security, not GhostNet; after it, GhostNet.
            case 52 -> client.setScreen(new io.github.efkrdnz.blockphone.client.screen.PhoneHomeScreen());
            case 56 -> client.currentScreen.mouseScrolled(640, 360, 0, -1);
            case 64 -> shot(client, "0a_home_before_jailbreak");
            case 66 -> server.execute(() -> {
                var player = server.getPlayerManager().getPlayer(self);
                System.out.println("[SpyDemo] starter phone tag: " + player.getCommandTags());
                io.github.efkrdnz.spytech.server.Jailbreak.use(player, player.getInventory().getStack(1));
            });
            case 72 -> client.setScreen(new io.github.efkrdnz.blockphone.client.screen.PhoneHomeScreen());
            case 76 -> client.currentScreen.mouseScrolled(640, 360, 0, -1);
            case 84 -> shot(client, "0b_home_after_jailbreak");
            case 90 -> client.setScreen(null);
            case 100 -> client.player.getInventory().selectedSlot = 1;
            case 110 -> shot(client, "1_world");
            case 115 -> HackMode.toggle();
            case 150 -> shot(client, "2_hack_mode");
            // Phone in hand for the hack: you point it at her.
            case 151 -> client.player.getInventory().selectedSlot = 0;
            case 155 -> act(client, "player", "bug");
            case 185 -> shot(client, "3_breaching");
            case 188 -> client.options.setPerspective(net.minecraft.client.option.Perspective.THIRD_PERSON_BACK);
            case 200 -> shot(client, "3b_breaching_third_person");
            case 202 -> client.options.setPerspective(net.minecraft.client.option.Perspective.THIRD_PERSON_FRONT);
            case 208 -> shot(client, "3c_breaching_front");
            case 212 -> client.options.setPerspective(net.minecraft.client.option.Perspective.FIRST_PERSON);
            case 238 -> shot(client, "4_access_granted");
            case 242 -> client.player.getInventory().selectedSlot = 1;
            // The camera on Alex's wall.
            case 270 -> server.execute(() -> look(server, self, Vec3d.ofCenter(cameraPos)));
            case 300 -> shot(client, "5_camera_menu");
            case 305 -> act(client, "camera", "hijack");
            case 380 -> act(client, "camera", "watch");
            case 395 -> {
                if (client.currentScreen instanceof CameraFeedScreen feed) {
                    Vec3d lens = Vec3d.ofCenter(cameraPos);
                    Vec3d to = alex.getPos().add(0, 1, 0).subtract(lens);
                    float yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z));
                    float pitch = (float) -Math.toDegrees(Math.atan2(to.y, Math.hypot(to.x, to.z)));
                    feed.setView(yaw, pitch, 1.2f);
                }
            }
            case 440 -> shot(client, "6_hijacked_camera");
            case 445 -> client.setScreen(new EyesScreen(null, alex.getUuid(), "Alex"));
            case 480 -> shot(client, "7_eyes");
            case 485 -> {
                client.setScreen(null);
                server.execute(() -> look(server, self, Vec3d.ofCenter(printerPos)));
            }
            case 515 -> act(client, "printer", "junk");
            case 570 -> shot(client, "8_printer_junk");
            case 575 -> {
                HackMode.toggle();
                Tracking.start(alex.getUuid(), "Alex");
                server.execute(() -> look(server, self, alex.getPos().add(12, 1, 0)));
            }
            case 640 -> shot(client, "9_tracking");
            // Alex hacks you back.
            case 650 -> server.execute(() -> {
                look(server, self, alex.getEyePos());
                Hacks.start(alex, "player", self.toString(), "bug", null);
            });
            case 690 -> shot(client, "10_intrusion");
            case 760 -> client.setScreen(new GhostNetScreen(null));
            case 800 -> shot(client, "11_ghostnet_app");
            case 805 -> client.currentScreen.mouseScrolled(client.getWindow().getScaledWidth() / 2.0, client.getWindow().getScaledHeight() / 2.0, 0, -30);
            case 820 -> shot(client, "12_ghostnet_security");
            case 830 -> client.setScreen(null);
            // A satellite strike on a hut to the north.
            case 835 -> server.execute(() -> buildTarget(server, self));
            case 860 -> client.setScreen(new SatelliteScreen(null));
            case 870 -> {
                SatelliteScreen map = (SatelliteScreen) client.currentScreen;
                map.aim(origin.getX(), origin.getZ() - 29);
                map.setRadius(7);
            }
            case 900 -> shot(client, "13_satellite_map");
            case 905 -> ((SatelliteScreen) client.currentScreen).fire();
            case 912 -> server.execute(() -> view(server, self, origin.add(0, 9, -6), Vec3d.ofCenter(origin.add(0, 0, -29))));
            case 960 -> shot(client, "14_strike_marked");
            case 1031 -> shot(client, "15_strike_impact");
            case 1090 -> shot(client, "16_crater");
            // Then Alex strikes back, right where you stand.
            case 1095 -> server.execute(() -> {
                view(server, self, origin, Vec3d.ofCenter(origin.add(0, 1, 6)));
                Strikes.call(alex, origin.getX() + 2, origin.getZ() + 3, 6);
            });
            case 1140 -> shot(client, "17_strike_warning");
            // Sabotage: a printer's options, a camera that blows up, and your own phone overheating.
            case 1240 -> {
                server.execute(() -> view(server, self, origin.add(0, 3, 0), Vec3d.ofCenter(printerPos)));
                HackMode.toggle();
            }
            case 1290 -> shot(client, "18_printer_options");
            case 1295 -> {
                server.execute(() -> view(server, self, origin.add(0, 3, 0), Vec3d.ofCenter(cameraPos)));
                act(client, "camera", "overload");
            }
            case 1420 -> shot(client, "19_camera_fuse");
            case 1462 -> shot(client, "20_camera_blown");
            case 1470 -> {
                HackMode.toggle();
                server.execute(() -> Sabotage.arm(server, Targets.find(server, Targets.PLAYER, self.toString()), alex.getUuid()));
            }
            case 1500 -> shot(client, "21_phone_overheating");
            // Fighting back: against the overheat for real, then each drill for practice.
            case 1504 -> SpyClient.fightBack();
            case 1530 -> shot(client, "22_fight_boot");
            case 1570 -> shot(client, "23_fight");
            case 1660 -> shot(client, "24_fight_result");
            case 1700 -> client.setScreen(FirewallScreen.practice(null, "filter"));
            case 1726 -> shot(client, "25_filter_boot");
            case 1762 -> shot(client, "26_filter");
            case 1820 -> shot(client, "27_filter_more");
            case 1890 -> client.setScreen(FirewallScreen.practice(null, "trace"));
            case 1930 -> shot(client, "28_trace");
            case 1941 -> shot(client, "29_trace_rules");
            case 1985 -> shot(client, "30_trace_won");
            case 1995 -> client.setScreen(FirewallScreen.practice(null, "sweep"));
            case 2050 -> shot(client, "31_sweep");
            case 2090 -> shot(client, "32_sweep_more");
            case 2260 -> shot(client, "33_sweep_won");
            case 2270 -> client.setScreen(FirewallScreen.practice(null, "filter"));
            case 2370 -> shot(client, "34_lost");
            // Alex's iron door.
            case 2375 -> {
                client.setScreen(null);
                server.execute(() -> look(server, self, Vec3d.ofCenter(doorPos.up()).add(0, -0.5, 0)));
            }
            case 2380 -> HackMode.toggle();
            case 2420 -> shot(client, "35_door");
            case 2425 -> act(client, "door", "open");
            case 2470 -> shot(client, "36_door_open");
            case 2480 -> client.scheduleStop();
            default -> {
            }
        }
    }

    /** Plays a firewall game the way a good player would, moving the mouse to where they'd click. */
    private static void autoplay(MinecraftClient client, FirewallScreen game, int tick) {
        int[] aim = game.demoAim();
        if (aim != null) {
            double scale = client.getWindow().getScaleFactor();
            org.lwjgl.glfw.GLFW.glfwSetCursorPos(client.getWindow().getHandle(), aim[0] * scale, aim[1] * scale);
        }
        // Practice traces wait a beat so the route shows before the rules go down.
        if (!game.game().equals("trace") || tick > 1935 || tick < 1700) {
            game.demoMove();
        }
    }

    /** Does an action to the first target of this kind that hack mode found. */
    private static void act(MinecraftClient client, String kind, String action) {
        for (SpyTarget target : HackMode.targets()) {
            if (target.kind().equals(kind)) {
                for (HackMode.Action a : HackMode.actions(target)) {
                    if (a.key().equals(action)) {
                        HackMode.act(target, a, null);
                        return;
                    }
                }
            }
        }
        System.out.println("DEMO no " + kind + " to " + action + " in " + HackMode.targets());
    }

    private void setUpWorld(MinecraftServer server, UUID self) {
        ServerPlayerEntity player = server.getPlayerManager().getPlayer(self);
        ServerWorld world = player.getServerWorld();
        world.setTimeOfDay(6000);
        origin = player.getBlockPos();
        BlockPos o = origin;
        // Alex's place to the south: a brick wall with a camera on it, a printer, a dog.
        for (int x = -6; x <= 6; x++) {
            for (int y = 0; y <= 4; y++) {
                world.setBlockState(o.add(x, y, 14), (y == 4 ? Blocks.STONE_BRICK_SLAB : Blocks.STONE_BRICKS).getDefaultState());
            }
        }
        // An iron door in the wall, which only a button inside opens.
        doorPos = o.add(-2, 0, 14);
        world.setBlockState(doorPos, Blocks.IRON_DOOR.getDefaultState().with(net.minecraft.block.DoorBlock.FACING, Direction.NORTH));
        world.setBlockState(doorPos.up(), Blocks.IRON_DOOR.getDefaultState().with(net.minecraft.block.DoorBlock.FACING, Direction.NORTH)
                .with(net.minecraft.block.DoorBlock.HALF, net.minecraft.block.enums.DoubleBlockHalf.UPPER));
        Block[] flowers = {Blocks.POPPY, Blocks.DANDELION, Blocks.CORNFLOWER, Blocks.ALLIUM, Blocks.OXEYE_DAISY};
        for (int x = -6; x <= 6; x++) {
            world.setBlockState(o.add(x, 0, 13), flowers[Math.floorMod(x, flowers.length)].getDefaultState());
            world.setBlockState(o.add(x, -1, 5), Blocks.DIRT_PATH.getDefaultState());
        }
        for (int[] p : new int[][]{{-6, 2}, {-7, 6}, {7, 3}, {8, 9}}) {
            world.setBlockState(o.add(p[0], 0, p[1]), Blocks.OAK_LEAVES.getDefaultState());
            world.setBlockState(o.add(p[0], 1, p[1]), Blocks.OAK_LEAVES.getDefaultState());
        }

        alex = FakePlayer.get(world, new GameProfile(UUID.nameUUIDFromBytes("spy-demo-alex".getBytes()), "Alex"));
        alex.refreshPositionAndAngles(o.getX() + 0.5, o.getY(), o.getZ() + 10.5, 180, 5);
        alex.setHeadYaw(180);
        alex.setBodyYaw(180);
        alex.equipStack(net.minecraft.entity.EquipmentSlot.MAINHAND, new ItemStack(PhoneItems.PHONE));
        alex.getInventory().setStack(8, new ItemStack(SpyItems.GHOSTNET_CHIP));
        server.getPlayerManager().sendToAll(PlayerListS2CPacket.entryFromPlayer(List.of(alex)));
        world.spawnEntity(alex);
        SpyServer.addTestPlayer(alex);
        // Alex hacks you later on, so Alex's phone is jailbroken.
        io.github.efkrdnz.spytech.server.SpyData.get(server).jailbroken.add(alex.getUuid());

        cameraPos = o.add(3, 3, 13);
        world.setBlockState(cameraPos, TechBlocks.SECURITY_CAMERA.getDefaultState().with(SecurityCameraBlock.FACING, Direction.NORTH));
        claim(world, cameraPos, alex.getUuid(), TechData.Type.CAMERA, "Back door");
        printerPos = o.add(-4, 0, 11);
        world.setBlockState(printerPos, TechBlocks.PRINTER.getDefaultState().with(PrinterBlock.FACING, Direction.NORTH));
        claim(world, printerPos, alex.getUuid(), TechData.Type.PRINTER, "Home printer");
        PrinterBlockEntity printer = (PrinterBlockEntity) world.getBlockEntity(printerPos);
        printer.addPaper(16);
        printer.addInk(2);

        WolfEntity dog = EntityType.WOLF.create(world);
        dog.refreshPositionAndAngles(o.getX() + 3.5, o.getY(), o.getZ() + 9.5, 200, 0);
        dog.setHeadYaw(200);
        dog.setBodyYaw(200);
        dog.setOwner(alex);
        dog.setTamed(true, true);
        dog.setAiDisabled(true);
        world.spawnEntity(dog);
        PetCams.attach(alex, dog, new ItemStack(TechBlocks.MINE_PRO));

        player.getInventory().setStack(0, new ItemStack(PhoneItems.PHONE));
        player.getInventory().setStack(1, new ItemStack(SpyItems.GHOSTNET_CHIP));
        player.getInventory().setStack(2, new ItemStack(SpyItems.FIREWALL_CHIP));
        player.getInventory().selectedSlot = 1;
        look(server, self, alex.getPos().add(0, 1.2, 0));
    }

    /** A hut, a pond and a few trees to the north, and an uplink for each of you. */
    private void buildTarget(MinecraftServer server, UUID self) {
        ServerPlayerEntity player = server.getPlayerManager().getPlayer(self);
        ServerWorld world = player.getServerWorld();
        BlockPos o = origin.add(0, 0, -29);
        for (int x = -3; x <= 3; x++) {
            for (int z = -3; z <= 3; z++) {
                boolean wall = Math.abs(x) == 3 || Math.abs(z) == 3;
                for (int y = 0; y <= 3; y++) {
                    Block block = !wall ? Blocks.AIR : (Math.abs(x) == 3 && Math.abs(z) == 3) ? Blocks.OAK_LOG
                            : y == 1 && (x == 0 || z == 0) ? Blocks.GLASS_PANE : Blocks.OAK_PLANKS;
                    world.setBlockState(o.add(x, y, z), block.getDefaultState());
                }
                world.setBlockState(o.add(x, 4, z), Blocks.SPRUCE_PLANKS.getDefaultState());
            }
        }
        for (int z = 4; z <= 22; z++) {
            world.setBlockState(o.add(0, -1, z), Blocks.DIRT_PATH.getDefaultState());
        }
        for (int x = 6; x <= 12; x++) {
            for (int z = -6; z <= 0; z++) {
                if ((x - 9) * (x - 9) + (z + 3) * (z + 3) <= 10) {
                    world.setBlockState(o.add(x, -1, z), Blocks.WATER.getDefaultState());
                }
            }
        }
        for (int[] t : new int[][]{{-8, -5}, {-10, 2}, {7, 6}, {-6, 9}, {12, -10}}) {
            for (int y = 0; y < 4; y++) {
                world.setBlockState(o.add(t[0], y, t[1]), Blocks.OAK_LOG.getDefaultState());
            }
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    for (int y = 3; y <= 5; y++) {
                        if (Math.abs(dx) + Math.abs(dz) + (y - 3) < 4 && world.getBlockState(o.add(t[0] + dx, y, t[1] + dz)).isAir()) {
                            world.setBlockState(o.add(t[0] + dx, y, t[1] + dz), Blocks.OAK_LEAVES.getDefaultState());
                        }
                    }
                }
            }
        }
        player.getInventory().setStack(3, new ItemStack(SpyItems.SATELLITE_UPLINK));
        alex.getInventory().setStack(7, new ItemStack(SpyItems.SATELLITE_UPLINK));
    }

    /** Moves the player here, flying, looking at a point. */
    private static void view(MinecraftServer server, UUID self, BlockPos at, Vec3d target) {
        ServerPlayerEntity player = server.getPlayerManager().getPlayer(self);
        player.getAbilities().flying = true;
        player.sendAbilitiesUpdate();
        Vec3d eye = Vec3d.ofBottomCenter(at).add(0, player.getStandingEyeHeight(), 0);
        Vec3d to = target.subtract(eye);
        float yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z));
        float pitch = (float) -Math.toDegrees(Math.atan2(to.y, Math.hypot(to.x, to.z)));
        player.networkHandler.requestTeleport(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, MathHelper.clamp(pitch, -90, 90));
    }

    /** Turns the player to look at this point. */
    private void look(MinecraftServer server, UUID self, Vec3d at) {
        ServerPlayerEntity player = server.getPlayerManager().getPlayer(self);
        Vec3d eye = Vec3d.of(origin).add(0.5, player.getStandingEyeHeight(), 0.5);
        Vec3d to = at.subtract(eye);
        float yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z));
        float pitch = (float) -Math.toDegrees(Math.atan2(to.y, Math.hypot(to.x, to.z)));
        player.networkHandler.requestTeleport(origin.getX() + 0.5, origin.getY(), origin.getZ() + 0.5,
                yaw, MathHelper.clamp(pitch, -90, 90));
    }

    private static void claim(ServerWorld world, BlockPos pos, UUID owner, TechData.Type type, @Nullable String name) {
        Devices.claim(world, pos, owner, type);
        TechData data = TechData.get(world.getServer());
        data.playerNames.put(owner, "Alex");
        if (name != null) {
            data.rename(data.find(TechData.id(world.getRegistryKey(), pos)), name);
            ((io.github.efkrdnz.blocktech.block.DeviceBlockEntity) world.getBlockEntity(pos)).setName(name);
        }
    }

    private static void shot(MinecraftClient client, String name) {
        ScreenshotRecorder.saveScreenshot(client.runDirectory, name + ".png", client.getFramebuffer(),
                message -> System.out.println("DEMO " + message.getString()));
    }
}
