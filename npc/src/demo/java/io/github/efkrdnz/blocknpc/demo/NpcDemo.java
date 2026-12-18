package io.github.efkrdnz.blocknpc.demo;

import com.google.gson.JsonObject;
import io.github.efkrdnz.blockphone.item.PhoneItems;
import io.github.efkrdnz.blocksocial.client.blockgram.FeedScreen;
import io.github.efkrdnz.blocksocial.client.blockgram.PostScreen;
import io.github.efkrdnz.blocksocial.client.call.CallScreen;
import io.github.efkrdnz.blocksocial.client.call.Calls;
import io.github.efkrdnz.blocksocial.client.messages.ChatScreen;
import io.github.efkrdnz.blocksocial.client.net.SocialClient;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.UUID;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.resource.DataConfiguration;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameMode;
import net.minecraft.world.GameRules;
import net.minecraft.world.gen.GeneratorOptions;
import net.minecraft.world.gen.WorldPresets;
import net.minecraft.world.level.LevelInfo;

/** Development only: a scripted tour of BlockNPC that saves screenshots, then quits. */
public class NpcDemo implements ClientModInitializer {
    private static final String WORLD = "NpcDemo" + System.currentTimeMillis();
    private static final String NAME = "Ayla";
    private static final String NPC = UUID.nameUUIDFromBytes("blocknpc:ayla".getBytes(StandardCharsets.UTF_8)).toString();
    private boolean started;
    private int tick = -1;
    private long photoPost = -1;
    private long myPost = -1;

    @Override
    public void onInitializeClient() {
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if ((screen instanceof TitleScreen || screen instanceof AccessibilityOnboardingScreen) && !started) {
                started = true;
                client.options.onboardAccessibility = false;
                client.options.pauseOnLostFocus = false;
                LevelInfo info = new LevelInfo(WORLD, GameMode.SURVIVAL, false, Difficulty.PEACEFUL, false,
                        new GameRules(), DataConfiguration.SAFE_MODE);
                client.createIntegratedServerLoader().createAndStart(WORLD, info, new GeneratorOptions(42L, false, false),
                        registries -> registries.get(RegistryKeys.WORLD_PRESET).getOrThrow(WorldPresets.FLAT)
                                .createDimensionsRegistryHolder(),
                        new TitleScreen());
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> System.out.println("DEMO chat: " + message.getString()));
    }

    private static void command(MinecraftClient client, String command) {
        client.getNetworkHandler().sendChatCommand(command);
    }

    private static JsonObject args(String... pairs) {
        JsonObject json = new JsonObject();
        for (int i = 0; i < pairs.length; i += 2) {
            json.addProperty(pairs[i], pairs[i + 1]);
        }
        return json;
    }

    private static void request(String action, JsonObject args) {
        SocialClient.request(action, args).whenComplete((json, error) ->
                System.out.println("DEMO " + action + ": " + (error != null ? error : json)));
    }

    private static void logCall(String when) {
        System.out.println("DEMO call " + when + ": " + Calls.state() + " bot=" + Calls.withBot());
    }

    private void tick(MinecraftClient client) {
        if (client.player == null || client.getServer() == null) {
            return;
        }
        tick++;
        MinecraftServer server = client.getServer();
        UUID self = client.player.getUuid();
        switch (tick) {
            case 30 -> client.getTutorialManager().setStep(net.minecraft.client.tutorial.TutorialStep.NONE);
            case 40 -> server.execute(() -> setUpWorld(server, self));
            case 80 -> command(client, "npc spawn " + NAME);
            case 130 -> lookAtNpc(client);
            case 150 -> shot(client, "01_npc");
            // It calls you, by command (without cheats).
            case 160 -> command(client, "npc call " + NAME);
            case 190 -> {
                client.setScreen(new CallScreen(null));
                logCall("ringing");
            }
            case 200 -> shot(client, "02_incoming_call");
            case 205 -> Calls.answer();
            case 240 -> {
                logCall("answered");
                shot(client, "03_on_call");
            }
            case 250 -> type(client, "How are you?");
            case 300 -> {
                logCall("reply");
                shot(client, "04_call_reply");
                client.setScreen(null);
            }
            case 315 -> {
                lookAtNpc(client);
                shot(client, "05_npc_on_phone");
            }
            case 320 -> command(client, "npc hangup " + NAME);
            case 345 -> logCall("after hangup");
            // It answers a text asking for a video call, and calls.
            case 400 -> request("send", args("to", NPC, "text", "Can you video call me?"));
            case 405 -> client.setScreen(new ChatScreen(null, NPC, NAME));
            case 474 -> shot(client, "06_chat");
            case 560 -> {
                logCall("video ringing");
                client.setScreen(new CallScreen(null));
                Calls.answer();
            }
            case 640 -> {
                logCall("video");
                shot(client, "07_video_call");
            }
            case 650 -> Calls.hangUp();
            case 670 -> client.setScreen(null);
            // Your own post gets a like and a comment.
            case 700 -> post(client);
            case 900 -> {
                if (myPost >= 0) {
                    client.setScreen(new PostScreen(null, myPost, () -> { }));
                }
            }
            case 930 -> {
                shot(client, "08_comment");
                request("comments", id(myPost));
                client.setScreen(null);
            }
            // It takes your photo.
            case 940 -> command(client, "npc photo " + NAME);
            case 1000 -> shot(client, "09_taking_photo");
            case 1200 -> {
                client.setScreen(new FeedScreen(null));
                SocialClient.request("feed", new JsonObject()).thenAccept(json -> System.out.println("DEMO feed: " + json));
            }
            case 1250 -> shot(client, "10_feed");
            case 1255 -> client.setScreen(null);
            // Catches up from far away, then strolls.
            case 1260 -> server.execute(() -> server.getPlayerManager().getPlayer(self).requestTeleport(400, -60, 400));
            case 1400 -> {
                command(client, "npc list");
                lookAtNpc(client);
            }
            case 1420 -> shot(client, "11_followed_far");
            case 1430 -> command(client, "npc remove " + NAME);
            case 1450 -> client.scheduleStop();
            default -> {
            }
        }
    }

    private static JsonObject id(long id) {
        JsonObject json = new JsonObject();
        json.addProperty("id", id);
        return json;
    }

    private static void type(MinecraftClient client, String text) {
        Screen screen = client.currentScreen;
        if (screen == null) {
            return;
        }
        for (var child : screen.children()) {
            if (child instanceof net.minecraft.client.gui.widget.TextFieldWidget field) {
                screen.setFocused(field);
                field.setText(text);
            }
        }
        screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER, 0, 0);
    }

    private static void lookAtNpc(MinecraftClient client) {
        client.world.getEntitiesByClass(io.github.efkrdnz.blocknpc.NpcEntity.class, client.player.getBoundingBox().expand(40), e -> true)
                .stream().findFirst().ifPresentOrElse(npc -> {
                    client.player.lookAt(net.minecraft.command.argument.EntityAnchorArgumentType.EntityAnchor.EYES, npc.getEyePos().add(0, -0.4, 0));
                    System.out.println("DEMO npc at " + npc.getPos() + ", you at " + client.player.getPos() + ", pose " + npc.phonePose());
                }, () -> System.out.println("DEMO no npc in sight"));
    }

    private void post(MinecraftClient client) {
        try {
            byte[] png;
            try (var in = Files.newInputStream(client.runDirectory.toPath().resolve("screenshots").resolve("01_npc.png"));
                 var image = net.minecraft.client.texture.NativeImage.read(in);
                 var small = io.github.efkrdnz.blockphone.client.photo.PhotoStorage.scaleDown(image, 800)) {
                png = small.getBytes();
            }
            JsonObject args = new JsonObject();
            args.addProperty("upload", SocialClient.upload(png));
            args.addProperty("caption", "My new friend!");
            args.add("details", new JsonObject());
            SocialClient.request("post", args).whenComplete((json, error) -> {
                System.out.println("DEMO post: " + (error != null ? error : json));
                if (json != null) {
                    JsonObject post = json.has("post") ? json.getAsJsonObject("post") : json;
                    myPost = post.get("id").getAsLong();
                }
            });
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static void setUpWorld(MinecraftServer server, UUID self) {
        ServerPlayerEntity player = server.getPlayerManager().getPlayer(self);
        ServerWorld world = player.getServerWorld();
        world.setTimeOfDay(5000);
        BlockPos o = player.getBlockPos();
        for (int x = -5; x <= 5; x++) {
            for (int y = 0; y <= 4; y++) {
                world.setBlockState(o.add(x, y, -5), (y == 4 ? Blocks.STONE_BRICK_SLAB : Blocks.BRICKS).getDefaultState());
            }
            world.setBlockState(o.add(x, 0, -4), (x % 2 == 0 ? Blocks.POPPY : Blocks.CORNFLOWER).getDefaultState());
        }
        player.getInventory().setStack(0, new ItemStack(PhoneItems.PHONE));
        player.getInventory().selectedSlot = 1;
        player.networkHandler.requestTeleport(o.getX() + 0.5, o.getY(), o.getZ() + 0.5, 0, 0);
    }

    private static void shot(MinecraftClient client, String name) {
        ScreenshotRecorder.saveScreenshot(client.runDirectory, name + ".png", client.getFramebuffer(),
                message -> System.out.println("DEMO " + message.getString()));
    }
}
