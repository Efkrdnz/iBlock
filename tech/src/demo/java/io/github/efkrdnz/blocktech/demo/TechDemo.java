package io.github.efkrdnz.blocktech.demo;

import io.github.efkrdnz.blocktech.block.Devices;
import io.github.efkrdnz.blocktech.block.PrinterBlock;
import io.github.efkrdnz.blocktech.block.PrinterBlockEntity;
import io.github.efkrdnz.blocktech.block.SecurityCameraBlock;
import io.github.efkrdnz.blocktech.block.TechBlocks;
import io.github.efkrdnz.blocktech.client.CameraFeedScreen;
import io.github.efkrdnz.blocktech.client.CamerasScreen;
import io.github.efkrdnz.blocktech.client.MineProRecorder;
import io.github.efkrdnz.blocktech.client.MineProScreen;
import io.github.efkrdnz.blocktech.client.PetFeedScreen;
import io.github.efkrdnz.blocktech.client.PrintScreen;
import io.github.efkrdnz.blocktech.client.TechClient;
import io.github.efkrdnz.blocktech.server.TechData;
import io.github.efkrdnz.blockphone.client.photo.PhotoStorage;
import io.github.efkrdnz.blockphone.client.screen.PhoneHomeScreen;
import io.github.efkrdnz.blockphone.item.PhoneItems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.decoration.ItemFrameEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.resource.DataConfiguration;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.village.VillagerProfession;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameMode;
import net.minecraft.world.GameRules;
import net.minecraft.world.gen.GeneratorOptions;
import net.minecraft.world.gen.WorldPresets;
import net.minecraft.world.level.LevelInfo;

/** Development only: a scripted tour of BlockTech that saves screenshots, then quits. */
public class TechDemo implements ClientModInitializer {
    private static final String WORLD = "TechDemo" + System.currentTimeMillis();
    private boolean started;
    private int tick = -1;
    private BlockPos origin;
    private BlockPos printerPos;
    private CameraFeedScreen feed;
    private PrintScreen print;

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
        // BLOCKTECH_DEMO_LONG_TICKS=N films yourself for N ticks instead of the short tour ending.
        String longSetting = System.getenv("BLOCKTECH_DEMO_LONG_TICKS");
        int longTicks = longSetting == null ? 0 : Integer.parseInt(longSetting);
        if (longTicks > 0 && tick > 760) {
            if (tick == 685 + longTicks) {
                MineProRecorder.toggleSelf();
            } else if (tick == 685 + longTicks + 400) {
                client.scheduleStop();
            }
            return;
        }
        switch (tick) {
            case 30 -> client.getTutorialManager().setStep(net.minecraft.client.tutorial.TutorialStep.NONE);
            case 40 -> server.execute(() -> setUpWorld(server, self));
            case 120 -> shot(client, "1_world");
            case 140 -> copyPhoto(client);
            case 150 -> client.setScreen(new PhoneHomeScreen());
            case 170 -> shot(client, "2_home");
            case 175 -> client.setScreen(new CamerasScreen(null));
            case 200 -> shot(client, "3_cameras");
            case 205 -> {
                feed = new CameraFeedScreen(new CamerasScreen(null), new ArrayList<>(TechClient.cameras()), 0);
                client.setScreen(feed);
            }
            case 250 -> shot(client, "4_feed_wall");
            case 255 -> feed.setView(-140, 25, 1.6f); // turn to the left along the wall and zoom in
            case 290 -> shot(client, "5_feed_turned");
            case 295 -> feed.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_E, 0, 0);
            case 330 -> shot(client, "6_feed_ceiling");
            case 335 -> feed.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_E, 0, 0);
            case 370 -> shot(client, "7_feed_floor");
            case 375 -> client.setScreen(null);
            case 400 -> shot(client, "8_world_turned");
            case 405 -> {
                print = new PrintScreen(null);
                client.setScreen(print);
            }
            case 418 -> shot(client, "9_print_empty");
            case 420 -> print.choose(newestPhoto(), 2);
            case 470 -> shot(client, "9_print");
            case 475 -> print.printNow();
            case 491 -> shot(client, "10_printing");
            case 510 -> shot(client, "10_printed");
            case 511 -> print.mouseScrolled(client.getWindow().getScaledWidth() / 2.0, client.getWindow().getScaledHeight() / 2.0, 0, -8);
            case 515 -> shot(client, "10_printer_card");
            case 516 -> print.nextPrinter();
            case 520 -> shot(client, "10_other_printer");
            case 521 -> {
                client.setScreen(null);
                server.execute(() -> hangPoster(server, self));
            }
            case 549 -> shot(client, "11_poster");
            case 551 -> client.setScreen(new io.github.efkrdnz.blocktech.client.CameraSettingsScreen(
                    new CamerasScreen(null), TechClient.cameras().get(0)));
            case 567 -> shot(client, "12_settings");
            case 570 -> {
                client.setScreen(null);
                server.execute(() -> mineProScene(server, self));
            }
            case 610 -> shot(client, "13_dog_minepro");
            case 615 -> {
                feed = new CameraFeedScreen(new CamerasScreen(null), new ArrayList<>(TechClient.cameras()), 0);
                client.setScreen(feed);
                feed.setView(168.7f, 10.5f, 4f);
            }
            case 650 -> shot(client, "14_wearing_minepro");
            case 655 -> client.setScreen(new MineProScreen(null));
            case 680 -> shot(client, "15_minepro_app");
            case 685 -> MineProRecorder.toggleSelf(); // film yourself, with the phone open
            case 715 -> client.setScreen(new PhoneHomeScreen());
            case 735 -> shot(client, "16_filming_self");
            case 760 -> client.setScreen(null);
            case 800 -> MineProRecorder.toggleSelf();
            case 805 -> client.setScreen(new PetFeedScreen(new MineProScreen(null), new ArrayList<>(TechClient.petCams()), 0));
            case 840 -> shot(client, "17_dog_feed");
            case 845 -> ((PetFeedScreen) client.currentScreen).record();
            case 905 -> ((PetFeedScreen) client.currentScreen).record();
            case 910 -> client.setScreen(null);
            case 1000 -> client.scheduleStop();
            default -> {
            }
        }
    }

    private void setUpWorld(MinecraftServer server, UUID self) {
        ServerPlayerEntity player = server.getPlayerManager().getPlayer(self);
        ServerWorld world = player.getServerWorld();
        world.setTimeOfDay(5000);
        origin = player.getBlockPos();
        BlockPos o = origin;
        // A brick wall to the south, with a camera on it and a printer in front.
        for (int x = -5; x <= 5; x++) {
            for (int y = 0; y <= 4; y++) {
                world.setBlockState(o.add(x, y, 8), (y == 4 ? Blocks.STONE_BRICK_SLAB : Blocks.STONE_BRICKS).getDefaultState());
            }
        }
        // A porch roof to the east, with a camera under it.
        for (int x = 4; x <= 7; x++) {
            for (int z = 1; z <= 4; z++) {
                world.setBlockState(o.add(x, 4, z), Blocks.SPRUCE_PLANKS.getDefaultState());
            }
        }
        for (int y = 0; y < 4; y++) {
            world.setBlockState(o.add(4, y, 1), Blocks.SPRUCE_FENCE.getDefaultState());
            world.setBlockState(o.add(7, y, 1), Blocks.SPRUCE_FENCE.getDefaultState());
            world.setBlockState(o.add(4, y, 4), Blocks.SPRUCE_FENCE.getDefaultState());
            world.setBlockState(o.add(7, y, 4), Blocks.SPRUCE_FENCE.getDefaultState());
        }
        // Something to watch: flowers, a path, a villager.
        Block[] flowers = {Blocks.POPPY, Blocks.DANDELION, Blocks.CORNFLOWER, Blocks.ALLIUM, Blocks.OXEYE_DAISY};
        for (int x = -5; x <= 5; x++) {
            world.setBlockState(o.add(x, 0, 7), flowers[Math.floorMod(x, flowers.length)].getDefaultState());
            world.setBlockState(o.add(x, -1, 3), Blocks.DIRT_PATH.getDefaultState());
        }
        for (int[] p : new int[][]{{-3, 0}, {-4, 2}, {-6, 5}}) {
            world.setBlockState(o.add(p[0], 0, p[1]), Blocks.OAK_LEAVES.getDefaultState());
        }

        BlockPos wallCam = o.add(2, 3, 7);
        world.setBlockState(wallCam, TechBlocks.SECURITY_CAMERA.getDefaultState().with(SecurityCameraBlock.FACING, Direction.NORTH));
        BlockPos ceilingCam = o.add(6, 3, 3);
        world.setBlockState(ceilingCam, TechBlocks.SECURITY_CAMERA.getDefaultState().with(SecurityCameraBlock.FACING, Direction.DOWN));
        BlockPos floorCam = o.add(-1, 0, 0);
        world.setBlockState(floorCam, TechBlocks.SECURITY_CAMERA.getDefaultState().with(SecurityCameraBlock.FACING, Direction.UP));
        printerPos = o.add(3, 0, 6);
        world.setBlockState(printerPos, TechBlocks.PRINTER.getDefaultState().with(PrinterBlock.FACING, Direction.NORTH));
        name(world, wallCam, self, TechData.Type.CAMERA, "Garden wall");
        name(world, ceilingCam, self, TechData.Type.CAMERA, "Porch");
        name(world, floorCam, self, TechData.Type.CAMERA, "Lawn");
        name(world, printerPos, self, TechData.Type.PRINTER, "Office printer");
        PrinterBlockEntity printer = (PrinterBlockEntity) world.getBlockEntity(printerPos);
        printer.addPaper(32);
        printer.addInk(4);
        // A second printer far away, out of loaded chunks, nearly empty.
        BlockPos cabin = o.add(600, 0, 0);
        world.setBlockState(cabin, TechBlocks.PRINTER.getDefaultState().with(PrinterBlock.FACING, Direction.NORTH));
        name(world, cabin, self, TechData.Type.PRINTER, "Cabin printer");
        PrinterBlockEntity cabinPrinter = (PrinterBlockEntity) world.getBlockEntity(cabin);
        cabinPrinter.addPaper(2);
        cabinPrinter.addInk(1);

        VillagerEntity villager = EntityType.VILLAGER.create(world);
        villager.refreshPositionAndAngles(o.add(0, 0, 3).toCenterPos().add(0, -0.5, 0), 180, 0);
        villager.setYaw(180);
        villager.setHeadYaw(180);
        villager.setBodyYaw(180);
        villager.setVillagerData(villager.getVillagerData().withProfession(VillagerProfession.LIBRARIAN));
        villager.setAiDisabled(true);
        world.spawnEntity(villager);

        player.getInventory().setStack(0, new ItemStack(PhoneItems.PHONE));
        player.getInventory().setStack(1, new ItemStack(TechBlocks.SECURITY_CAMERA_ITEM, 4));
        player.getInventory().setStack(2, new ItemStack(TechBlocks.PRINTER_ITEM));
        player.getInventory().setStack(3, new ItemStack(Items.PAPER, 64));
        player.getInventory().selectedSlot = 1;
        player.networkHandler.requestTeleport(o.getX() + 0.5, o.getY(), o.getZ() - 2.5, -20, 12);
    }

    /** A MinePro on your head and one on a dog. */
    private void mineProScene(MinecraftServer server, UUID self) {
        ServerPlayerEntity player = server.getPlayerManager().getPlayer(self);
        ServerWorld world = player.getServerWorld();
        player.equipStack(net.minecraft.entity.EquipmentSlot.HEAD, new ItemStack(TechBlocks.MINE_PRO));
        net.minecraft.entity.passive.WolfEntity dog = EntityType.WOLF.create(world);
        dog.refreshPositionAndAngles(origin.add(1, 0, 1).toCenterPos().add(0, -0.5, 0), 160, 0);
        dog.setHeadYaw(160);
        dog.setBodyYaw(160);
        dog.setOwner(player);
        dog.setTamed(true, true);
        dog.setAiDisabled(true);
        world.spawnEntity(dog);
        io.github.efkrdnz.blocktech.server.PetCams.attach(player, dog, new ItemStack(TechBlocks.MINE_PRO));
        player.networkHandler.requestTeleport(origin.getX() + 0.5, origin.getY(), origin.getZ() - 2.5, -15, 25);
    }

    private static void name(ServerWorld world, BlockPos pos, UUID owner, TechData.Type type, String name) {
        Devices.claim(world, pos, owner, type);
        TechData data = TechData.get(world.getServer());
        data.rename(data.find(TechData.id(world.getRegistryKey(), pos)), name);
        ((io.github.efkrdnz.blocktech.block.DeviceBlockEntity) world.getBlockEntity(pos)).setName(name);
    }

    /** Puts the first screenshot in the phone's gallery, so there is a photo to print. */
    private static void copyPhoto(MinecraftClient client) {
        try {
            Path shot = client.runDirectory.toPath().resolve("screenshots").resolve("1_world.png");
            Files.createDirectories(PhotoStorage.photosDir());
            Files.copy(shot, PhotoStorage.photosDir().resolve("garden.png"), StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static Path newestPhoto() {
        return PhotoStorage.list(PhotoStorage.photosDir()).get(0);
    }

    /** Hangs the printed 2×2 poster on the wall in item frames, as a player would. */
    private void hangPoster(MinecraftServer server, UUID self) {
        ServerPlayerEntity player = server.getPlayerManager().getPlayer(self);
        ServerWorld world = player.getServerWorld();
        List<ItemEntity> maps = new ArrayList<>(world.getEntitiesByClass(ItemEntity.class, new Box(printerPos).expand(3),
                item -> item.getStack().isOf(Items.FILLED_MAP)));
        maps.sort(Comparator.comparingInt(item -> item.getStack().get(DataComponentTypes.MAP_ID).id()));
        for (int x = -5; x <= 5; x++) {
            world.setBlockState(origin.add(x, 0, 7), Blocks.AIR.getDefaultState());
        }
        // Seen from the north, the left column is to the east.
        BlockPos[] spots = {origin.add(-1, 2, 7), origin.add(-2, 2, 7), origin.add(-1, 1, 7), origin.add(-2, 1, 7)};
        for (int i = 0; i < Math.min(4, maps.size()); i++) {
            ItemFrameEntity frame = new ItemFrameEntity(world, spots[i], Direction.NORTH);
            frame.setHeldItemStack(maps.get(i).getStack().copy(), false);
            world.spawnEntity(frame);
            maps.get(i).discard();
        }
        player.networkHandler.requestTeleport(origin.getX() - 1, origin.getY(), origin.getZ() + 3.5, 0, 8);
    }

    private static void shot(MinecraftClient client, String name) {
        ScreenshotRecorder.saveScreenshot(client.runDirectory, name + ".png", client.getFramebuffer(),
                message -> System.out.println("DEMO " + message.getString()));
    }
}
