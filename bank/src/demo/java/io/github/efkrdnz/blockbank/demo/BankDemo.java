package io.github.efkrdnz.blockbank.demo;

import io.github.efkrdnz.blockbank.block.BankBlocks;
import io.github.efkrdnz.blockbank.client.AtmScreen;
import io.github.efkrdnz.blockbank.client.BankScreen;
import io.github.efkrdnz.blockbank.client.TransferScreen;
import io.github.efkrdnz.blockbank.server.BankData;
import io.github.efkrdnz.blockbank.server.BankServer;
import io.github.efkrdnz.blockphone.client.screen.PhoneHomeScreen;
import io.github.efkrdnz.blockphone.item.PhoneItems;
import java.util.UUID;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.resource.DataConfiguration;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.village.TradeOffer;
import net.minecraft.village.TradeOfferList;
import net.minecraft.village.TradedItem;
import net.minecraft.village.VillagerProfession;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameMode;
import net.minecraft.world.GameRules;
import net.minecraft.world.gen.GeneratorOptions;
import net.minecraft.world.gen.WorldPresets;
import net.minecraft.world.level.LevelInfo;

/** Development only: a scripted tour of BlockBank that saves screenshots, then quits. */
public class BankDemo implements ClientModInitializer {
    private static final String WORLD = "BankDemo" + System.currentTimeMillis();
    private boolean started;
    private int tick = -1;
    private BlockPos atm;

    @Override
    public void onInitializeClient() {
        // The first launch shows the accessibility screen instead of the title screen; start from either.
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
        // Keep recipe and tutorial pop-ups out of the pictures.
        client.getToastManager().clear();
        MinecraftClient mc = client;
        switch (tick) {
            case 30 -> client.getTutorialManager().setStep(net.minecraft.client.tutorial.TutorialStep.NONE);
            case 40 -> client.getServer().execute(() -> setUpWorld(client.getServer(), client.player.getUuid()));
            case 80 -> client.setScreen(new PhoneHomeScreen());
            case 100 -> shot(mc, "1_home");
            case 105 -> client.setScreen(new BankScreen(null));
            case 130 -> shot(mc, "2_bank");
            case 135 -> {
                TransferScreen transfer = new TransferScreen(new BankScreen(null), ALEX.toString(), "Alex");
                client.setScreen(transfer);
                transfer.children().stream().filter(c -> c instanceof TextFieldWidget).map(c -> (TextFieldWidget) c)
                        .findFirst().ifPresent(field -> field.setText("15"));
                transfer.children().stream().filter(c -> c instanceof TextFieldWidget).map(c -> (TextFieldWidget) c)
                        .skip(1).findFirst().ifPresent(field -> field.setText("for the wheat"));
            }
            case 150 -> shot(mc, "3_send");
            case 155 -> client.setScreen(new AtmScreen(atm));
            case 175 -> shot(mc, "4_atm");
            case 180 -> {
                client.setScreen(null);
                client.getServer().execute(() -> openTrade(client.getServer(), client.player.getUuid()));
            }
            case 220 -> shot(mc, "5_villager_phone");
            // Like pressing Esc: the server gets the slots back, so the phone returns to the inventory.
            case 225 -> client.player.closeHandledScreen();
            case 260 -> shot(mc, "6_world");
            case 270 -> client.scheduleStop();
            default -> {
            }
        }
    }

    private static final UUID ALEX = UUID.nameUUIDFromBytes("Alex".getBytes());

    private void setUpWorld(MinecraftServer server, UUID self) {
        ServerPlayerEntity player = server.getPlayerManager().getPlayer(self);
        BankData data = BankData.get(server);
        data.names.put(ALEX, "Alex");
        data.markDirty();
        BankServer.change(server, self, 64, "deposit", "", "");
        BankServer.change(server, self, 20, "received", "Alex", "for the iron");
        BankServer.change(server, self, -12, "sent", "Alex", "rent");
        BankServer.change(server, self, -5, "villager", "Farmer", "");
        player.getInventory().setStack(0, new ItemStack(PhoneItems.PHONE));
        player.getInventory().setStack(1, new ItemStack(Items.EMERALD, 23));
        player.getInventory().setStack(2, new ItemStack(Items.EMERALD_BLOCK, 2));
        Direction facing = player.getHorizontalFacing();
        BlockPos base = player.getBlockPos().offset(facing, 3);
        atm = base.offset(facing.rotateYClockwise(), -1);
        player.getServerWorld().setBlockState(atm, BankBlocks.ATM.getDefaultState()
                .with(net.minecraft.block.HorizontalFacingBlock.FACING, facing.getOpposite()));
        VillagerEntity villager = EntityType.VILLAGER.create(player.getServerWorld());
        villager.refreshPositionAndAngles(base.offset(facing.rotateYClockwise(), 1).toCenterPos().add(0, -0.5, 0),
                facing.getOpposite().asRotation(), 0);
        float yaw = facing.getOpposite().asRotation();
        villager.setYaw(yaw);
        villager.setHeadYaw(yaw);
        villager.setBodyYaw(yaw);
        villager.setVillagerData(villager.getVillagerData().withProfession(VillagerProfession.FARMER).withLevel(2));
        villager.setAiDisabled(true);
        TradeOfferList offers = villager.getOffers();
        offers.clear();
        offers.add(new TradeOffer(new TradedItem(Items.EMERALD, 1), new ItemStack(Items.BREAD, 6), 16, 1, 0.05f));
        offers.add(new TradeOffer(new TradedItem(Items.EMERALD, 3), new ItemStack(Items.PUMPKIN_PIE, 4), 12, 5, 0.05f));
        offers.add(new TradeOffer(new TradedItem(Items.EMERALD, 4), new ItemStack(Items.GOLDEN_CARROT, 3), 12, 10, 0.05f));
        player.getServerWorld().spawnEntity(villager);
        demoVillager = villager;
        player.getServerWorld().setTimeOfDay(6000);
    }

    private VillagerEntity demoVillager;

    private void openTrade(MinecraftServer server, UUID self) {
        ServerPlayerEntity player = server.getPlayerManager().getPlayer(self);
        demoVillager.setCustomer(player);
        demoVillager.sendOffers(player, demoVillager.getDisplayName(), 2);
        // Put the phone where the emeralds go, as a player would.
        ItemStack phone = player.getInventory().getStack(0);
        player.getInventory().setStack(0, ItemStack.EMPTY);
        player.currentScreenHandler.getSlot(0).setStack(phone);
        player.currentScreenHandler.sendContentUpdates();
    }

    private static void shot(MinecraftClient client, String name) {
        ScreenshotRecorder.saveScreenshot(client.runDirectory, name + ".png", client.getFramebuffer(),
                message -> System.out.println("DEMO " + message.getString()));
    }
}
