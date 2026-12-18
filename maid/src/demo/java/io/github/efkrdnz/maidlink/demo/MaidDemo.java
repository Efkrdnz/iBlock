package io.github.efkrdnz.maidlink.demo;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.init.InitEntities;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.efkrdnz.maidlink.ai.AiProvider;
import io.github.efkrdnz.maidlink.ai.AiSettings;
import io.github.efkrdnz.blocksocial.client.call.CallScreen;
import io.github.efkrdnz.blocksocial.client.call.Calls;
import io.github.efkrdnz.maidlink.client.messages.MaidMessageScreen;
import io.github.efkrdnz.blocksocial.client.messages.MessagesScreen;
import io.github.efkrdnz.blocksocial.client.messages.PlayerPickerScreen;
import io.github.efkrdnz.maidlink.client.MaidEntry;
import io.github.efkrdnz.maidlink.client.MaidListScreen;
import io.github.efkrdnz.maidlink.client.MaidNet;
import io.github.efkrdnz.maidlink.client.MaidSettingsScreen;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.block.Blocks;
import net.minecraft.block.CropBlock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.passive.CowEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.resource.DataConfiguration;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameMode;
import net.minecraft.world.GameRules;
import net.minecraft.world.gen.GeneratorOptions;
import net.minecraft.world.gen.WorldPresets;
import net.minecraft.world.level.LevelInfo;

/**
 * Development only: a scripted tour of MaidLink that saves screenshots, then quits. A pretend
 * AI server on this computer answers, so no API key is needed.
 */
public class MaidDemo implements ClientModInitializer {
    private static final String WORLD = "MaidDemo" + System.currentTimeMillis();
    private boolean started;
    private int tick = -1;
    private BlockPos origin;
    private UUID mia;
    private final Map<String, MaidEntry> entries = new HashMap<>();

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
        // Touhou Little Maid's "install Patchouli" tip covers the view.
        client.inGameHud.getChatHud().clear(false);
        MinecraftServer server = client.getServer();
        UUID self = client.player.getUuid();
        String gearRun = System.getenv("MAIDLINK_GEAR_DEMO");
        if (gearRun != null) {
            int phase = tick / 70;
            String mode = phase == 0 ? "sky" : phase == 1 ? "dark" : "classic";
            String name = gearRun + "_" + mode;
            switch (tick % 70) {
                case 10 -> {
                    io.github.efkrdnz.blockphone.client.api.PhoneAppearance.setModern(phase < 2);
                    io.github.efkrdnz.blockphone.client.settings.PhoneSettings.setDarkMode(phase == 1);
                    client.setScreen(new MaidListScreen(null));
                }
                case 30 -> shot(client, name);
                case 33, 37, 41 -> {
                    // A window resize can clear the hit list until the next frame.
                    if (client.currentScreen instanceof io.github.efkrdnz.maidlink.client.MaidSettingsScreen) break;
                    var screen = (MaidListScreen) client.currentScreen;
                    var frame = screen.frame();
                    boolean hit = screen.mouseClicked(frame.screenRight() - 9, frame.contentTop() + 6, 0);
                    System.out.println("GEAR " + name + " hit=" + hit + " opened=" + client.currentScreen.getClass().getSimpleName());
                }
                case 46 -> shot(client, name + "_settings");
                case 49 -> client.setScreen(new io.github.efkrdnz.blockphone.client.screen.ScrollingAppScreen(
                        net.minecraft.text.Text.literal("Controls"), null, 0xff335577) {
                    {
                        addTitleButton(new String[]{"   o   ","   o   ","   o   ","ooooooo","   o   ","   o   ","   o   "}, () -> {});
                        addTitleButton(new String[]{" ooo ","o   o","o  oo","o    "," ooo "}, () -> {});
                        addTitleButton(new String[]{"o  o"," oo ","o  o"}, () -> {});
                    }
                    protected int renderScrolled(net.minecraft.client.gui.DrawContext c, int x, int y, int w, int mx, int my) {
                        return 0;
                    }
                });
                case 64 -> shot(client, name + "_controls");
                case 68 -> { if (phase == 2) client.scheduleStop(); }
            }
            return;
        }
        if ("1".equals(System.getenv("MAIDLINK_INPUT_DEMO"))) {
            switch (tick) {
                case 20 -> client.setScreen(new io.github.efkrdnz.maidlink.client.MaidSettingsScreen(null));
                case 40 -> shot(client, "voice_settings");
                case 45 -> {
                    var screen = client.currentScreen;
                    try {
                        var field = screen.getClass().getDeclaredField("inputButton");
                        field.setAccessible(true);
                        var button = (io.github.efkrdnz.blockphone.client.screen.PixelButton) field.get(screen);
                        screen.mouseClicked(button.x() + 5, button.y() + 5, 0);
                    } catch (ReflectiveOperationException e) {
                        throw new IllegalStateException(e);
                    }
                }
                case 70 -> shot(client, "microphone");
                case 90 -> client.scheduleStop();
            }
            return;
        }
        switch (tick) {
            case 30 -> {
                client.player.getInventory().selectedSlot = 1;
                // No microphone here: the recorder makes up a voice instead.
                System.setProperty("blockphone.video.fakeMic", "true");
                client.getTutorialManager().setStep(net.minecraft.client.tutorial.TutorialStep.NONE);
                try {
                    AiSettings settings = AiSettings.get();
                    settings.provider = AiProvider.OPENAI;
                    settings.setBase(AiProvider.OPENAI, "http://127.0.0.1:" + FakeAi.start() + "/v1");
                    settings.setModel(AiProvider.OPENAI, "maid-demo");
                    settings.bubbles = true;
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }
            case 40 -> server.execute(() -> setUpWorld(server, self));
            case 110 -> shot(client, "1_world");
            case 115 -> client.setScreen(new MaidListScreen(null));
            case 120 -> MaidNet.request("maids", new JsonObject()).thenAccept(json -> {
                for (JsonElement e : json.getAsJsonArray("maids")) {
                    MaidEntry entry = MaidEntry.of(e.getAsJsonObject());
                    entries.put(entry.name(), entry);
                }
            });
            case 160 -> shot(client, "2_list");
            case 165 -> client.setScreen(new MaidMessageScreen(new MessagesScreen(null), entries.get("Mia")));
            case 175 -> ((MaidMessageScreen) client.currentScreen).demoSend("Hi Mia! What's in your bag?");
            case 235 -> ((MaidMessageScreen) client.currentScreen).demoSend("Is anything dangerous around you?");
            case 295 -> ((MaidMessageScreen) client.currentScreen).demoSend("Please stay there and wait for me");
            case 350 -> shot(client, "3_chat");
            case 355 -> {
                client.setScreen(null);
                server.execute(() -> view(server, self, origin.add(-3, 0, 1), miaPos(server).add(0, 1.2, 0)));
            }
            case 395 -> shot(client, "4_sitting_bubble");
            case 400 -> client.setScreen(new MessagesScreen(null));
            case 425 -> shot(client, "5_messages");
            case 430 -> client.setScreen(new PlayerPickerScreen(client.currentScreen));
            case 450 -> shot(client, "6_new_message");
            case 455 -> {
                server.execute(() -> view(server, self, origin.add(-6, 0, 8), miaPos(server).add(0, 1, 0)));
                client.setScreen(new MaidMessageScreen(new MessagesScreen(null), entries.get("Mia")));
            }
            case 465 -> ((MaidMessageScreen) client.currentScreen).demoCall();
            case 490 -> shot(client, "7_ringing");
            case 595 -> shot(client, "8_video_call");
            case 600 -> ((CallScreen) client.currentScreen).typeAndSay("Can you see the wheat field?");
            case 665 -> shot(client, "9_call_reply");
            // Esc with the phone in hand: the phone goes down, the call stays on its screen.
            case 670 -> client.player.getInventory().selectedSlot = 0;
            case 690 -> client.currentScreen.close();
            case 730 -> shot(client, "10_call_in_hand");
            // Phone put away: now the call is in the little window, top right.
            case 732 -> client.player.getInventory().selectedSlot = 1;
            case 760 -> shot(client, "11_call_window");
            case 765 -> {
                Calls.hangUp();
                client.setScreen(new MaidMessageScreen(new MessagesScreen(null), entries.get("Mia")));
            }
            case 780 -> shot(client, "12_after_call");
            case 785 -> {
                client.setScreen(new MaidMessageScreen(new MessagesScreen(null), entries.get("Rin")));
                ((MaidMessageScreen) client.currentScreen).demoCall();
            }
            case 905 -> shot(client, "13_no_video");
            // A voice call: she hears you and answers out loud.
            case 906 -> {
                Calls.hangUp();
                client.setScreen(new MaidMessageScreen(new MessagesScreen(null), entries.get("Mia")));
                ((MaidMessageScreen) client.currentScreen).demoVoiceCall();
            }
            // The made-up microphone talks for 1.5 s every 4.5 s: she hears it on her own.
            case 985, 995, 1005, 1015, 1025, 1035, 1045, 1055, 1065, 1075 -> shot(client, "voice_" + tick);
            case 1080 -> {
                Calls.toggleMute(); // Muted: her answer stays up.
                shot(client, "voice_1080");
            }
            case 1088 -> shot(client, "voice_1088");
            case 1090 -> {
                Calls.hangUp();
                client.setScreen(new MaidMessageScreen(new MessagesScreen(null), entries.get("Mia")));
            }
            case 1105 -> shot(client, "18_voice_chat");
            case 1110 -> {
                Calls.hangUp();
                client.setScreen(null);
                AiSettings settings = AiSettings.get();
                settings.provider = AiProvider.ANTHROPIC;
                settings.setKey(AiProvider.ANTHROPIC, "sk-ant-demo-key-not-real-7f3a");
                client.setScreen(new MaidSettingsScreen(null));
            }
            case 1135 -> shot(client, "14_settings");
            case 1145 -> {
                client.setScreen(null);
                AiSettings settings = AiSettings.get();
                settings.setKey(AiProvider.ANTHROPIC, "");
                settings.provider = AiProvider.OPENAI;
                settings.save();
                client.scheduleStop();
            }
            default -> {
            }
        }
    }

    private Vec3d miaPos(MinecraftServer server) {
        for (ServerWorld world : server.getWorlds()) {
            if (world.getEntity(mia) != null) {
                return world.getEntity(mia).getPos();
            }
        }
        return Vec3d.ofCenter(origin);
    }

    private void setUpWorld(MinecraftServer server, UUID self) {
        ServerPlayerEntity player = server.getPlayerManager().getPlayer(self);
        ServerWorld world = player.getServerWorld();
        server.getGameRules().get(GameRules.DO_DAYLIGHT_CYCLE).set(false, server);
        world.setTimeOfDay(3000);
        origin = player.getBlockPos();
        // A wheat field, a chest and a cow, a few blocks north.
        BlockPos field = origin.add(-4, -1, -12);
        for (int x = 0; x < 9; x++) {
            for (int z = 0; z < 6; z++) {
                BlockPos ground = field.add(x, 0, z);
                if (x == 4) {
                    world.setBlockState(ground, Blocks.WATER.getDefaultState());
                    continue;
                }
                world.setBlockState(ground, Blocks.FARMLAND.getDefaultState());
                world.setBlockState(ground.up(), Blocks.WHEAT.getDefaultState().with(CropBlock.AGE, (x + z) % 3 == 0 ? 3 : 7));
            }
        }
        world.setBlockState(origin.add(5, 0, -9), Blocks.CHEST.getDefaultState());
        world.setBlockState(origin.add(6, 0, -9), Blocks.CRAFTING_TABLE.getDefaultState());
        CowEntity cow = EntityType.COW.create(world);
        cow.refreshPositionAndAngles(origin.getX() + 7.5, origin.getY(), origin.getZ() - 4.5, 40, 0);
        cow.setAiDisabled(true);
        world.spawnEntity(cow);

        // She sits by the field from the start, so she doesn't wander off before the photos.
        EntityMaid first = maid(world, player, "Mia", origin.add(1, 0, -5), 160);
        first.setInSittingPose(true);
        first.equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_HOE));
        first.getMaidInv().setStackInSlot(0, new ItemStack(Items.BREAD, 6));
        first.getMaidInv().setStackInSlot(1, new ItemStack(Items.WHEAT, 23));
        first.getMaidInv().setStackInSlot(2, new ItemStack(Items.WHEAT_SEEDS, 14));
        first.getMaidInv().setStackInSlot(3, new ItemStack(Items.CAKE));
        mia = first.getUuid();

        // A second maid far away, past the phone's camera range, kept loaded on the server.
        BlockPos far = origin.add(420, 0, 0);
        world.setChunkForced(new ChunkPos(far).x, new ChunkPos(far).z, true);
        EntityMaid second = maid(world, player, "Rin", far, 0);
        second.setInSittingPose(true);
        second.equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.FISHING_ROD));

        player.getInventory().setStack(0, new ItemStack(io.github.efkrdnz.blockphone.item.PhoneItems.PHONE));
        player.getInventory().selectedSlot = 1;
        view(server, self, origin.add(-3, 0, 2), Vec3d.ofCenter(origin.add(1, 1, -7)));
    }

    private static EntityMaid maid(ServerWorld world, ServerPlayerEntity owner, String name, BlockPos at, float yaw) {
        EntityMaid maid = InitEntities.MAID.create(world);
        maid.refreshPositionAndAngles(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, 0);
        maid.setHeadYaw(yaw);
        maid.setBodyYaw(yaw);
        maid.setOwnerUuid(owner.getUuid());
        maid.setTamed(true, true);
        maid.setCustomName(Text.literal(name));
        maid.setHomeModeEnable(true);
        world.spawnEntity(maid);
        return maid;
    }

    /** Moves the player here, looking at a point. */
    private static void view(MinecraftServer server, UUID self, BlockPos at, Vec3d target) {
        ServerPlayerEntity player = server.getPlayerManager().getPlayer(self);
        Vec3d eye = Vec3d.ofBottomCenter(at).add(0, player.getStandingEyeHeight(), 0);
        Vec3d to = target.subtract(eye);
        float yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z));
        float pitch = (float) -Math.toDegrees(Math.atan2(to.y, Math.hypot(to.x, to.z)));
        player.networkHandler.requestTeleport(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, MathHelper.clamp(pitch, -90, 90));
    }

    private static void shot(MinecraftClient client, String name) {
        ScreenshotRecorder.saveScreenshot(client.runDirectory, name + ".png", client.getFramebuffer(),
                message -> System.out.println("DEMO " + message.getString()));
    }
}
