package io.github.efkrdnz.spytech.test;

import com.google.gson.JsonObject;
import com.mojang.authlib.GameProfile;
import io.github.efkrdnz.blocktech.TechHooks;
import io.github.efkrdnz.blocktech.block.Devices;
import io.github.efkrdnz.blocktech.block.PrinterBlock;
import io.github.efkrdnz.blocktech.block.PrinterBlockEntity;
import io.github.efkrdnz.blocktech.block.SecurityCameraBlock;
import io.github.efkrdnz.blocktech.block.SecurityCameraBlockEntity;
import io.github.efkrdnz.blocktech.block.TechBlocks;
import io.github.efkrdnz.blocktech.server.TechData;
import io.github.efkrdnz.blocktech.server.TechServer;
import io.github.efkrdnz.blockphone.item.PhoneItems;
import io.github.efkrdnz.spytech.firewall.FirewallGame;
import io.github.efkrdnz.spytech.firewall.stash.ArcadeGames;
import io.github.efkrdnz.spytech.item.SpyItems;
import io.github.efkrdnz.spytech.server.Firewall;
import io.github.efkrdnz.spytech.server.Hacks;
import io.github.efkrdnz.spytech.server.Jailbreak;
import io.github.efkrdnz.spytech.server.Doors;
import io.github.efkrdnz.spytech.server.SpyCommands;
import io.github.efkrdnz.spytech.server.SpyConfig;
import io.github.efkrdnz.spytech.server.SpyData;
import io.github.efkrdnz.spytech.server.SpyServer;
import com.google.gson.JsonArray;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.command.argument.EntityAnchorArgumentType;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.passive.PigEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

/** Runs on a real server: ./gradlew :spy:runGametest */
public class SpyGameTest implements FabricGameTest {
    /** Short hacks, so the tests don't wait long. */
    private static void fastConfig() {
        SpyConfig config = new SpyConfig();
        config.bugSeconds = 0.5;
        config.hijackSeconds = 0.5;
        config.jamSeconds = 0.5;
        config.junkSeconds = 0.5;
        config.scanCooldownSeconds = 0;
        config.strikeWarningSeconds = 0.05;
        config.strikeMinRadius = 1;
        config.overloadSeconds = 0.5;
        config.fuseSeconds = 0.25;
        config.phoneFuseSeconds = 0.25;
        config.overloadBreaksBlocks = false;
        config.doorSeconds = 0.25;
        config.lockSeconds = 0.25;
        SpyConfig.set(config);
    }

    /** A made-up player standing on this block of the test area, looking along +z. */
    private static FakePlayer player(TestContext ctx, String name, BlockPos relative) {
        FakePlayer player = FakePlayer.get(ctx.getWorld(), new GameProfile(UUID.randomUUID(), name));
        Vec3d at = Vec3d.ofBottomCenter(ctx.getAbsolutePos(relative));
        player.refreshPositionAndAngles(at.x, at.y, at.z, 0, 0);
        SpyServer.addTestPlayer(player);
        SpyServer.forgetCooldowns(player.getUuid());
        // Most tests are about hacking, so their players start with a jailbroken phone.
        SpyData.get(ctx.getWorld().getServer()).jailbroken.add(player.getUuid());
        return player;
    }

    private static void give(ServerPlayerEntity player, net.minecraft.item.Item item) {
        player.getInventory().insertStack(new ItemStack(item));
    }

    private static String refusal(Runnable action) {
        try {
            action.run();
            return "none";
        } catch (SpyServer.Refused | TechServer.Refused e) {
            return e.getMessage();
        }
    }

    private static JsonObject hack(ServerPlayerEntity hacker, String kind, String id, String action) {
        SpyServer.forgetCooldowns(hacker.getUuid());
        JsonObject args = new JsonObject();
        args.addProperty("kind", kind);
        args.addProperty("id", id);
        args.addProperty("action", action);
        return SpyServer.dispatch(hacker, "hack", args);
    }

    private static String strike(ServerPlayerEntity caller, int x, int z, int radius) {
        return refusal(() -> {
            SpyServer.forgetCooldowns(caller.getUuid());
            JsonObject args = new JsonObject();
            args.addProperty("x", x);
            args.addProperty("z", z);
            args.addProperty("radius", radius);
            SpyServer.dispatch(caller, "strike", args);
        });
    }

    private static String cameraId(TestContext ctx, BlockPos relative, ServerPlayerEntity owner) {
        ctx.setBlockState(relative, TechBlocks.SECURITY_CAMERA.getDefaultState().with(SecurityCameraBlock.FACING, Direction.DOWN));
        BlockPos pos = ctx.getAbsolutePos(relative);
        Devices.claim(ctx.getWorld(), pos, owner.getUuid(), TechData.Type.CAMERA);
        return TechData.id(ctx.getWorld().getRegistryKey(), pos);
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void bugNeedsChip(TestContext ctx) {
        fastConfig();
        FakePlayer hacker = player(ctx, "Hacker", new BlockPos(1, 1, 1));
        FakePlayer victim = player(ctx, "Victim", new BlockPos(1, 1, 5));
        String refused = refusal(() -> hack(hacker, "player", victim.getUuidAsString(), "bug"));
        ctx.assertTrue(refused.equals("no_chip"), "hacking without a chip was " + refused);
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void jailbreakUnlocksGhostNet(TestContext ctx) {
        fastConfig();
        FakePlayer hacker = player(ctx, "Hacker", new BlockPos(1, 1, 1));
        FakePlayer victim = player(ctx, "Victim", new BlockPos(1, 1, 5));
        SpyData.get(ctx.getWorld().getServer()).jailbroken.remove(hacker.getUuid());
        give(hacker, SpyItems.GHOSTNET_CHIP);
        // A chip alone isn't enough, but your own phone's defences always work.
        String refused = refusal(() -> hack(hacker, "player", victim.getUuidAsString(), "bug"));
        ctx.assertTrue(refused.equals("no_jailbreak"), "hacking without a jailbreak was " + refused);
        refused = refusal(() -> SpyServer.dispatch(hacker, "bugs", new JsonObject()));
        ctx.assertTrue(refused.equals("no_jailbreak"), "listing bugs without a jailbreak was " + refused);
        SpyServer.dispatch(hacker, "phone_scan", new JsonObject());
        SpyServer.dispatch(hacker, "log", new JsonObject());
        // No phone to jailbreak: nothing happens and the chip stays.
        ItemStack chip = hacker.getInventory().getStack(hacker.getInventory().getSlotWithStack(new ItemStack(SpyItems.GHOSTNET_CHIP)));
        Jailbreak.use(hacker, chip);
        ctx.assertFalse(Jailbreak.has(hacker), "jailbroken without a phone");
        ctx.assertTrue(chip.getCount() == 1, "chip used up without a phone");
        // With a phone: jailbroken, and the chip is used up.
        give(hacker, io.github.efkrdnz.blockphone.item.PhoneItems.PHONE);
        Jailbreak.use(hacker, chip);
        ctx.assertTrue(Jailbreak.has(hacker), "not jailbroken with a phone");
        ctx.assertTrue(chip.isEmpty(), "chip not used up");
        // Hacking now needs another chip in the inventory.
        refused = refusal(() -> hack(hacker, "player", victim.getUuidAsString(), "bug"));
        ctx.assertTrue(refused.equals("no_chip"), "hacking without a second chip was " + refused);
        // Servers can turn the jailbreak off: then everyone has GhostNet.
        SpyData.get(ctx.getWorld().getServer()).jailbroken.remove(hacker.getUuid());
        SpyConfig.get().requireJailbreak = false;
        ctx.assertTrue(Jailbreak.has(hacker), "jailbreak still needed with requireJailbreak off");
        SpyConfig.get().requireJailbreak = true;
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void starterPhoneOnlyOnce(TestContext ctx) {
        FakePlayer newcomer = player(ctx, "Newcomer", new BlockPos(1, 1, 1));
        ctx.assertTrue(io.github.efkrdnz.blockphone.item.StarterPhone.give(newcomer), "no starter phone");
        ctx.assertTrue(SpyItems.carries(newcomer, io.github.efkrdnz.blockphone.item.PhoneItems.PHONE), "phone not in the inventory");
        newcomer.getInventory().clear();
        ctx.assertFalse(io.github.efkrdnz.blockphone.item.StarterPhone.give(newcomer), "a second starter phone");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void bugIsPlantedAfterTheHack(TestContext ctx) {
        fastConfig();
        FakePlayer hacker = player(ctx, "Hacker", new BlockPos(1, 1, 1));
        FakePlayer victim = player(ctx, "Victim", new BlockPos(1, 1, 5));
        give(hacker, SpyItems.GHOSTNET_CHIP);
        int ticks = hack(hacker, "player", victim.getUuidAsString(), "bug").get("ticks").getAsInt();
        SpyData data = SpyData.get(ctx.getWorld().getServer());
        ctx.assertFalse(data.bugged(hacker.getUuid(), victim.getUuid()), "bugged before the hack finished");
        ctx.runAtTick(ticks + 3, () -> {
            ctx.assertTrue(data.bugged(hacker.getUuid(), victim.getUuid()), "no bug after the hack");
            // Now the bug works: the hacker can find the victim, and nobody else can.
            SpyServer.forgetCooldowns(hacker.getUuid());
            JsonObject args = new JsonObject();
            args.addProperty("id", victim.getUuidAsString());
            JsonObject found = SpyServer.dispatch(hacker, "locate", args);
            ctx.assertTrue(Math.abs(found.get("z").getAsDouble() - victim.getZ()) < 0.01, "located in the wrong place");
            FakePlayer stranger = player(ctx, "Stranger", new BlockPos(2, 1, 1));
            String refused = refusal(() -> SpyServer.dispatch(stranger, "locate", args));
            ctx.assertTrue(refused.equals("not_bugged"), "a stranger locating the victim was " + refused);
            ctx.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void wallsBlockHacks(TestContext ctx) {
        fastConfig();
        FakePlayer hacker = player(ctx, "Hacker", new BlockPos(1, 1, 1));
        FakePlayer victim = player(ctx, "Victim", new BlockPos(1, 1, 5));
        give(hacker, SpyItems.GHOSTNET_CHIP);
        for (int x = 0; x < 3; x++) {
            for (int y = 1; y < 4; y++) {
                ctx.setBlockState(new BlockPos(x, y, 3), Blocks.STONE.getDefaultState());
            }
        }
        String refused = refusal(() -> hack(hacker, "player", victim.getUuidAsString(), "bug"));
        ctx.assertTrue(refused.equals("no_sight"), "hacking through a wall was " + refused);
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void walkingAwayCutsTheHack(TestContext ctx) {
        fastConfig();
        FakePlayer hacker = player(ctx, "Hacker", new BlockPos(1, 1, 1));
        FakePlayer victim = player(ctx, "Victim", new BlockPos(1, 1, 5));
        give(hacker, SpyItems.GHOSTNET_CHIP);
        int ticks = hack(hacker, "player", victim.getUuidAsString(), "bug").get("ticks").getAsInt();
        ctx.runAtTick(2, () -> victim.refreshPositionAndAngles(victim.getX(), victim.getY(), victim.getZ() + 60, 0, 0));
        ctx.runAtTick(ticks + 5, () -> {
            ctx.assertFalse(SpyData.get(ctx.getWorld().getServer()).bugged(hacker.getUuid(), victim.getUuid()),
                    "bugged although the victim got away");
            ctx.assertTrue(Hacks.job(hacker.getUuid()) == null, "the hack is still running");
            ctx.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void firewallSlowsAndNames(TestContext ctx) {
        fastConfig();
        FakePlayer hacker = player(ctx, "Hacker", new BlockPos(1, 1, 1));
        FakePlayer victim = player(ctx, "Victim", new BlockPos(1, 1, 5));
        give(hacker, SpyItems.GHOSTNET_CHIP);
        give(victim, SpyItems.FIREWALL_CHIP);
        JsonObject started = hack(hacker, "player", victim.getUuidAsString(), "bug");
        SpyConfig config = SpyConfig.get();
        ctx.assertTrue(started.get("firewall").getAsBoolean(), "the firewall wasn't noticed");
        ctx.assertTrue(started.get("ticks").getAsInt() == config.ticks(config.bugSeconds * config.firewallSlowdown),
                "the firewall didn't slow the hack: " + started.get("ticks"));
        SpyData.LogEntry entry = SpyData.get(ctx.getWorld().getServer()).log(victim.getUuid()).getFirst();
        ctx.assertTrue(entry.kind().equals("intrusion") && entry.who().equals("Hacker"), "the log doesn't name the hacker");
        Hacks.cancel(ctx.getWorld().getServer(), hacker.getUuid());
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void phoneScanRemovesBugs(TestContext ctx) {
        fastConfig();
        FakePlayer hacker = player(ctx, "Hacker", new BlockPos(1, 1, 1));
        FakePlayer victim = player(ctx, "Victim", new BlockPos(1, 1, 5));
        SpyData data = SpyData.get(ctx.getWorld().getServer());
        data.addBug(hacker.getUuid(), victim.getUuid());
        JsonObject result = SpyServer.dispatch(victim, "phone_scan", new JsonObject());
        ctx.assertTrue(result.get("removed").getAsInt() == 1, "the scan didn't find the bug");
        ctx.assertTrue(result.getAsJsonArray("by").get(0).getAsString().isEmpty(), "named the hacker without a firewall");
        ctx.assertFalse(data.bugged(hacker.getUuid(), victim.getUuid()), "the bug is still there");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void hijackedCameraCanBeTurned(TestContext ctx) {
        fastConfig();
        FakePlayer owner = player(ctx, "Owner", new BlockPos(0, 1, 0));
        FakePlayer hacker = player(ctx, "Hacker", new BlockPos(1, 1, 1));
        give(hacker, SpyItems.GHOSTNET_CHIP);
        String camera = cameraId(ctx, new BlockPos(1, 4, 5), owner);
        JsonObject aim = new JsonObject();
        aim.addProperty("id", camera);
        aim.addProperty("yaw", 90);
        aim.addProperty("pitch", 60);
        String before = refusal(() -> TechServer.dispatch(hacker, "aim", aim));
        ctx.assertTrue(before.equals("not_found"), "turning someone else's camera was " + before);
        int ticks = hack(hacker, "camera", camera, "hijack").get("ticks").getAsInt();
        ctx.runAtTick(ticks + 3, () -> {
            ctx.assertTrue(Hacks.hasAccess(hacker.getUuid(), camera), "no access after the hijack");
            TechServer.forgetCooldowns(hacker.getUuid());
            JsonObject turned = TechServer.dispatch(hacker, "aim", aim);
            ctx.assertTrue(turned.has("yaw"), "the hijacker couldn't turn the camera");
            ctx.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void jammedCameraSendsNoAlerts(TestContext ctx) {
        fastConfig();
        FakePlayer owner = player(ctx, "Owner", new BlockPos(0, 1, 0));
        FakePlayer hacker = player(ctx, "Hacker", new BlockPos(1, 1, 1));
        give(hacker, SpyItems.GHOSTNET_CHIP);
        String camera = cameraId(ctx, new BlockPos(1, 4, 5), owner);
        ctx.assertFalse(TechHooks.alertsMuted.test(camera), "muted before the jam");
        int ticks = hack(hacker, "camera", camera, "jam").get("ticks").getAsInt();
        ctx.runAtTick(ticks + 3, () -> {
            ctx.assertTrue(TechHooks.alertsMuted.test(camera), "the jam didn't mute the camera");
            ctx.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void hackedPrinterPrintsJunk(TestContext ctx) {
        fastConfig();
        FakePlayer owner = player(ctx, "Owner", new BlockPos(0, 1, 0));
        FakePlayer hacker = player(ctx, "Hacker", new BlockPos(1, 1, 1));
        give(hacker, SpyItems.GHOSTNET_CHIP);
        BlockPos relative = new BlockPos(1, 1, 5);
        ctx.setBlockState(relative, TechBlocks.PRINTER.getDefaultState().with(PrinterBlock.FACING, Direction.NORTH));
        BlockPos pos = ctx.getAbsolutePos(relative);
        Devices.claim(ctx.getWorld(), pos, owner.getUuid(), TechData.Type.PRINTER);
        PrinterBlockEntity printer = (PrinterBlockEntity) ctx.getWorld().getBlockEntity(pos);
        printer.addPaper(2);
        printer.addInk(2);
        int paper = printer.paper();
        String id = TechData.id(ctx.getWorld().getRegistryKey(), pos);
        int ticks = hack(hacker, "printer", id, "junk").get("ticks").getAsInt();
        ctx.runAtTick(ticks + 3, () -> {
            ctx.assertTrue(printer.paper() == paper - 1, "no paper was used");
            boolean map = !ctx.getWorld().getEntitiesByClass(ItemEntity.class, new Box(pos).expand(3),
                    item -> item.getStack().isOf(Items.FILLED_MAP)).isEmpty();
            ctx.assertTrue(map, "no junk page came out");
            ctx.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void yourOwnDevicesCantBeHacked(TestContext ctx) {
        fastConfig();
        FakePlayer owner = player(ctx, "Owner", new BlockPos(1, 1, 1));
        give(owner, SpyItems.GHOSTNET_CHIP);
        String camera = cameraId(ctx, new BlockPos(1, 4, 5), owner);
        String refused = refusal(() -> hack(owner, "camera", camera, "hijack"));
        ctx.assertTrue(refused.equals("yours"), "hacking your own camera was " + refused);
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void strikeCarvesACrater(TestContext ctx) {
        fastConfig();
        for (int x = 1; x <= 7; x++) {
            for (int z = 1; z <= 7; z++) {
                ctx.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
            }
        }
        for (int y = 2; y <= 4; y++) {
            ctx.setBlockState(new BlockPos(4, y, 4), Blocks.OAK_PLANKS);
        }
        ctx.setBlockState(new BlockPos(1, 2, 7), Blocks.OBSIDIAN);
        PigEntity pig = ctx.spawnEntity(EntityType.PIG, new BlockPos(5, 2, 4));
        FakePlayer caller = player(ctx, "Caller", new BlockPos(1, 2, 1));
        give(caller, SpyItems.SATELLITE_UPLINK);
        BlockPos center = ctx.getAbsolutePos(new BlockPos(4, 1, 4));
        String refused = strike(caller, center.getX(), center.getZ(), 2);
        ctx.assertTrue(refused.equals("none"), "the strike was " + refused);
        ctx.runAtTick(6, () -> {
            for (int y = 1; y <= 4; y++) {
                ctx.assertTrue(ctx.getBlockState(new BlockPos(4, y, 4)).isAir(), "block left at the centre, height " + y + ": " + ctx.getBlockState(new BlockPos(4, y, 4)));
            }
            ctx.expectBlock(Blocks.STONE, new BlockPos(1, 1, 4));
            ctx.expectBlock(Blocks.OBSIDIAN, new BlockPos(1, 2, 7));
            ctx.assertFalse(pig.isAlive(), "the pig in the blast survived");
            ctx.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void strikeRules(TestContext ctx) {
        fastConfig();
        FakePlayer caller = player(ctx, "Caller", new BlockPos(1, 1, 1));
        BlockPos center = ctx.getAbsolutePos(new BlockPos(4, 0, 4));
        String refused = strike(caller, center.getX(), center.getZ(), 1);
        ctx.assertTrue(refused.equals("no_uplink"), "striking without an uplink was " + refused);
        give(caller, SpyItems.SATELLITE_UPLINK);
        refused = strike(caller, center.getX() + 1_000, center.getZ(), 1);
        ctx.assertTrue(refused.equals("too_far"), "striking 1000 blocks away was " + refused);
        refused = strike(caller, center.getX(), center.getZ(), 1);
        ctx.assertTrue(refused.equals("none"), "the first strike was " + refused);
        refused = strike(caller, center.getX(), center.getZ(), 1);
        ctx.assertTrue(refused.equals("strike_busy"), "a second strike before the first landed was " + refused);
        ctx.runAtTick(6, () -> {
            String again = strike(caller, center.getX(), center.getZ(), 1);
            ctx.assertTrue(again.equals("strike_wait"), "a strike while recharging was " + again);
            ctx.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void cameraSelfDestructs(TestContext ctx) {
        fastConfig();
        FakePlayer owner = player(ctx, "Owner", new BlockPos(0, 1, 0));
        FakePlayer hacker = player(ctx, "Hacker", new BlockPos(1, 1, 1));
        give(hacker, SpyItems.GHOSTNET_CHIP);
        String camera = cameraId(ctx, new BlockPos(1, 4, 5), owner);
        int ticks = hack(hacker, "camera", camera, "overload").get("ticks").getAsInt();
        ctx.runAtTick(ticks + 2, () -> {
            ctx.expectBlock(TechBlocks.SECURITY_CAMERA, new BlockPos(1, 4, 5));
            String again = refusal(() -> hack(hacker, "camera", camera, "overload"));
            ctx.assertTrue(again.equals("already_armed"), "a second self-destruct was " + again);
        });
        ctx.runAtTick(ticks + 12, () -> {
            ctx.expectBlock(Blocks.AIR, new BlockPos(1, 4, 5));
            ctx.assertTrue(TechData.get(ctx.getWorld().getServer()).find(camera) == null, "the camera is still on its owner's list");
            ctx.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void phoneSelfDestructs(TestContext ctx) {
        fastConfig();
        FakePlayer hacker = player(ctx, "Hacker", new BlockPos(1, 1, 1));
        FakePlayer victim = player(ctx, "Victim", new BlockPos(1, 1, 5));
        give(hacker, SpyItems.GHOSTNET_CHIP);
        give(victim, PhoneItems.PHONE);
        String refused = refusal(() -> hack(hacker, "player", victim.getUuidAsString(), "overload"));
        ctx.assertTrue(refused.equals("not_bugged"), "overloading a phone that isn't bugged was " + refused);
        int bug = hack(hacker, "player", victim.getUuidAsString(), "bug").get("ticks").getAsInt();
        SpyData data = SpyData.get(ctx.getWorld().getServer());
        ctx.runAtTick(bug + 3, () -> {
            ctx.assertTrue(data.bugged(hacker.getUuid(), victim.getUuid()), "no bug to start from");
            int ticks = hack(hacker, "player", victim.getUuidAsString(), "overload").get("ticks").getAsInt();
            ctx.runAtTick(bug + 3 + ticks + 12, () -> {
                ctx.assertFalse(victim.getInventory().contains(new ItemStack(PhoneItems.PHONE)), "the phone survived");
                ctx.assertFalse(data.bugged(hacker.getUuid(), victim.getUuid()), "a blown-up phone is still bugged");
                ctx.complete();
            });
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void paperStormEmptiesThePrinter(TestContext ctx) {
        fastConfig();
        FakePlayer owner = player(ctx, "Owner", new BlockPos(0, 1, 0));
        FakePlayer hacker = player(ctx, "Hacker", new BlockPos(1, 1, 1));
        give(hacker, SpyItems.GHOSTNET_CHIP);
        BlockPos relative = new BlockPos(1, 1, 5);
        ctx.setBlockState(relative, TechBlocks.PRINTER.getDefaultState().with(PrinterBlock.FACING, Direction.NORTH));
        BlockPos pos = ctx.getAbsolutePos(relative);
        Devices.claim(ctx.getWorld(), pos, owner.getUuid(), TechData.Type.PRINTER);
        PrinterBlockEntity printer = (PrinterBlockEntity) ctx.getWorld().getBlockEntity(pos);
        printer.addPaper(4);
        printer.addInk(8);
        int paper = printer.paper();
        String id = TechData.id(ctx.getWorld().getRegistryKey(), pos);
        int ticks = hack(hacker, "printer", id, "storm").get("ticks").getAsInt();
        ctx.runAtTick(ticks + 80, () -> {
            ctx.assertTrue(paper - printer.paper() >= 3, "the storm printed only " + (paper - printer.paper()) + " pages");
            ctx.complete();
        });
    }

    // ---- Firewall ------------------------------------------------------------------------------

    /** What a perfect player sends for this game. */
    private static JsonObject perfect(String game, long seed) {
        JsonObject answer = new JsonObject();
        JsonArray list = new JsonArray();
        switch (game) {
            case FirewallGame.FILTER -> {
                FirewallGame.Filter filter = new FirewallGame.Filter(seed);
                int t = FirewallGame.INTRO_MS;
                for (FirewallGame.Filter.Packet p : filter.packets) {
                    list.add(pair(t + 400, p.bad() ? 1 : 0));
                    t += 400 + FirewallGame.Filter.GAP_MS;
                }
                answer.add("verdicts", list);
            }
            case FirewallGame.TRACE -> {
                for (int n : new FirewallGame.Trace(seed).solve()) {
                    list.add(pair(FirewallGame.INTRO_MS + 50, n));
                }
                answer.add("rules", list);
            }
            default -> {
                FirewallGame.Sweep sweep = new FirewallGame.Sweep(seed);
                for (FirewallGame.Sweep.Open o : sweep.opens) {
                    list.add(pair(o.at() + 300, o.port()));
                }
                answer.add("closes", list);
            }
        }
        return answer;
    }

    private static JsonArray pair(int a, int b) {
        JsonArray pair = new JsonArray();
        pair.add(a);
        pair.add(b);
        return pair;
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void firewallDrillsCanBeWonAndLost(TestContext ctx) {
        for (long seed = 1; seed <= 300; seed++) {
            FirewallGame.Filter filter = new FirewallGame.Filter(seed);
            int bad = 0;
            for (FirewallGame.Filter.Packet p : filter.packets) {
                bad += p.bad() ? 1 : 0;
            }
            ctx.assertTrue(bad >= 4 && bad <= 6, bad + " bad packets, seed " + seed);
            ctx.assertTrue(filter.wins(pairs(perfect(FirewallGame.FILTER, seed), "verdicts")), "a perfect filter lost, seed " + seed);
            ctx.assertFalse(filter.wins(new int[0][]), "letting everything through won, seed " + seed);
            int[][] dropAll = new int[FirewallGame.Filter.PACKETS][];
            int t = FirewallGame.INTRO_MS;
            for (int i = 0; i < dropAll.length; i++) {
                dropAll[i] = new int[]{t + 100, 1};
                t += 100 + FirewallGame.Filter.GAP_MS;
            }
            ctx.assertFalse(filter.wins(dropAll), "dropping everything won, seed " + seed);

            FirewallGame.Trace trace = new FirewallGame.Trace(seed);
            int[] cut = trace.solve();
            ctx.assertTrue(cut.length > 0 && cut.length <= FirewallGame.Trace.RULES, "no cut within the rules, seed " + seed);
            ctx.assertTrue(trace.wins(pairs(perfect(FirewallGame.TRACE, seed), "rules")), "a perfect trace lost, seed " + seed);
            ctx.assertFalse(trace.wins(new int[0][]), "doing nothing stopped the trace, seed " + seed);

            FirewallGame.Sweep sweep = new FirewallGame.Sweep(seed);
            ctx.assertTrue(sweep.opens.size() >= 8, "only " + sweep.opens.size() + " ports open, seed " + seed);
            ctx.assertTrue(sweep.wins(pairs(perfect(FirewallGame.SWEEP, seed), "closes")), "a perfect scan defence lost, seed " + seed);
            ctx.assertFalse(sweep.wins(new int[0][]), "closing nothing survived the scan, seed " + seed);
        }
        ctx.complete();
    }

    private static int[][] pairs(JsonObject answer, String key) {
        JsonArray list = answer.getAsJsonArray(key);
        int[][] out = new int[list.size()][];
        for (int i = 0; i < out.length; i++) {
            JsonArray pair = list.get(i).getAsJsonArray();
            out[i] = new int[]{pair.get(0).getAsInt(), pair.get(1).getAsInt()};
        }
        return out;
    }

    private static JsonArray arcadeBrick(long seed) {
        ArcadeGames.Brick brick = new ArcadeGames.Brick(seed);
        ArcadeGames.Brick.Play play = new ArcadeGames.Brick.Play();
        JsonArray list = new JsonArray();
        for (int ms = play.swingFrom; ms < ArcadeGames.Brick.LIMIT_MS && !play.over(); ms++) {
            if (ms >= play.swingFrom && Math.abs(brick.brickAt(play.filled, ms - play.swingFrom) - brick.hole[play.filled]) < 0.005f) {
                brick.drop(play, ms);
                list.add(ms);
            }
        }
        return list;
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void stashedArcadeGamesStillWork(TestContext ctx) {
        for (long seed = 1; seed <= 300; seed++) {
            ArcadeGames.Brick brick = new ArcadeGames.Brick(seed);
            JsonArray drops = arcadeBrick(seed);
            int[] good = new int[drops.size()];
            for (int i = 0; i < good.length; i++) {
                good[i] = drops.get(i).getAsInt();
            }
            ctx.assertTrue(brick.wins(good), "a perfect Brick it up lost, seed " + seed);
            ctx.assertFalse(brick.wins(new int[0]), "Brick it up won without playing");
            // Holes never overlap, and fit inside the wall.
            for (int i = 0; i < ArcadeGames.Brick.HOLES; i++) {
                float w = ArcadeGames.Brick.WIDTH[i];
                ctx.assertTrue(brick.hole[i] - w / 2 >= 0 && brick.hole[i] + w / 2 <= 1, "a hole sticks out of the wall");
            }

            ArcadeGames.Squash squash = new ArcadeGames.Squash(seed);
            List<int[]> swings = new ArrayList<>();
            List<int[]> files = new ArrayList<>();
            for (ArcadeGames.Squash.Pop pop : squash.pops) {
                (pop.bug() ? swings : files).add(new int[]{pop.at() + 60, pop.port()});
            }
            ctx.assertTrue(squash.wins(swings.toArray(new int[0][])), "a perfect Squash lost, seed " + seed);
            ctx.assertFalse(squash.wins(files.toArray(new int[0][])), "hitting only files won Squash");
            ctx.assertTrue(squash.limit() < 9_000, "Squash runs too long: " + squash.limit());

            ArcadeGames.Honeypot honeypot = new ArcadeGames.Honeypot(seed);
            int[] solution = honeypot.solve();
            ctx.assertTrue(solution != null, "a Honeypot with no way through, seed " + seed);
            ctx.assertTrue(honeypot.wins(solution, 3_000), "the Honeypot's own solution lost, seed " + seed);
            ctx.assertFalse(honeypot.wins(new int[solution.length], 3_000), "a Honeypot was dealt already solved");
            ctx.assertFalse(honeypot.wins(solution, ArcadeGames.Honeypot.LIMIT_MS + 1), "a late Honeypot won");
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void fightingBackThrowsTheHackerOut(TestContext ctx) {
        fastConfig();
        FakePlayer hacker = player(ctx, "Hacker", new BlockPos(1, 1, 1));
        FakePlayer victim = player(ctx, "Victim", new BlockPos(1, 1, 5));
        give(hacker, SpyItems.GHOSTNET_CHIP);
        String refused = refusal(() -> SpyServer.dispatch(victim, "firewall", new JsonObject()));
        ctx.assertTrue(refused.equals("no_firewall"), "fighting without a firewall was " + refused);
        give(victim, SpyItems.FIREWALL_CHIP);
        SpyServer.forgetCooldowns(victim.getUuid());
        refused = refusal(() -> SpyServer.dispatch(victim, "firewall", new JsonObject()));
        ctx.assertTrue(refused.equals("nothing_to_fight"), "fighting nothing was " + refused);
        int ticks = hack(hacker, "player", victim.getUuidAsString(), "bug").get("ticks").getAsInt();
        SpyServer.forgetCooldowns(victim.getUuid());
        JsonObject fight = SpyServer.dispatch(victim, "firewall", new JsonObject());
        ctx.assertTrue(fight.get("who").getAsString().equals("Hacker"), "the fight doesn't name the hacker");
        SpyData data = SpyData.get(ctx.getWorld().getServer());
        // While the victim plays, the hack stands still.
        ctx.runAtTick(ticks + 10, () -> {
            ctx.assertFalse(data.bugged(hacker.getUuid(), victim.getUuid()), "the hack went through during the fight");
            ctx.assertTrue(Hacks.job(hacker.getUuid()) != null, "the hack ended during the fight");
            JsonObject result = SpyServer.dispatch(victim, "firewall_answer",
                    perfect(fight.get("game").getAsString(), fight.get("seed").getAsLong()));
            ctx.assertTrue(result.get("won").getAsBoolean(), "a perfect game lost the fight");
            ctx.assertTrue(Hacks.job(hacker.getUuid()) == null, "the hacker is still connected");
            String again = refusal(() -> hack(hacker, "player", victim.getUuidAsString(), "bug"));
            ctx.assertTrue(again.equals("firewall_lockout"), "hacking straight back in was " + again);
            ctx.assertTrue(data.log(victim.getUuid()).getFirst().kind().equals("blocked"), "the block isn't in the log");
        });
        ctx.runAtTick(2 * ticks + 15, () -> {
            ctx.assertFalse(data.bugged(hacker.getUuid(), victim.getUuid()), "bugged after being thrown out");
            ctx.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void losingTheFightLetsThemIn(TestContext ctx) {
        fastConfig();
        FakePlayer hacker = player(ctx, "Hacker", new BlockPos(1, 1, 1));
        FakePlayer victim = player(ctx, "Victim", new BlockPos(1, 1, 5));
        give(hacker, SpyItems.GHOSTNET_CHIP);
        give(victim, SpyItems.FIREWALL_CHIP);
        hack(hacker, "player", victim.getUuidAsString(), "bug");
        JsonObject fight = SpyServer.dispatch(victim, "firewall", new JsonObject());
        String game = fight.get("game").getAsString();
        JsonObject nothing = new JsonObject();
        nothing.add(game.equals(FirewallGame.FILTER) ? "verdicts" : game.equals(FirewallGame.TRACE) ? "rules" : "closes", new JsonArray());
        JsonObject result = SpyServer.dispatch(victim, "firewall_answer", nothing);
        ctx.assertFalse(result.get("won").getAsBoolean(), "doing nothing won the fight");
        SpyData data = SpyData.get(ctx.getWorld().getServer());
        // A lost fight lets the hack straight through, without waiting out its time.
        ctx.runAtTick(3, () -> {
            ctx.assertTrue(data.bugged(hacker.getUuid(), victim.getUuid()), "the hack didn't go through after a lost fight");
            ctx.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void fightingCoolsAnOverheatingPhone(TestContext ctx) {
        fastConfig();
        SpyConfig.get().phoneFuseSeconds = 1;
        FakePlayer hacker = player(ctx, "Hacker", new BlockPos(1, 1, 1));
        FakePlayer victim = player(ctx, "Victim", new BlockPos(1, 1, 5));
        give(hacker, SpyItems.GHOSTNET_CHIP);
        give(victim, PhoneItems.PHONE);
        SpyData data = SpyData.get(ctx.getWorld().getServer());
        data.addBug(hacker.getUuid(), victim.getUuid());
        int ticks = hack(hacker, "player", victim.getUuidAsString(), "overload").get("ticks").getAsInt();
        ctx.runAtTick(ticks + 3, () -> {
            give(victim, SpyItems.FIREWALL_CHIP);
            JsonObject fight = SpyServer.dispatch(victim, "firewall", new JsonObject());
            ctx.assertTrue(fight.get("threat").getAsString().equals(Firewall.OVERHEAT), "the fight isn't against the overheat");
            // Held while they play: well past the fuse, the phone is still there.
            ctx.runAtTick(ticks + 3 + 40, () -> {
                ctx.assertTrue(victim.getInventory().contains(new ItemStack(PhoneItems.PHONE)), "the phone blew during the fight");
                JsonObject result = SpyServer.dispatch(victim, "firewall_answer",
                        perfect(fight.get("game").getAsString(), fight.get("seed").getAsLong()));
                ctx.assertTrue(result.get("won").getAsBoolean(), "a perfect game lost");
            });
            ctx.runAtTick(ticks + 3 + 80, () -> {
                ctx.assertTrue(victim.getInventory().contains(new ItemStack(PhoneItems.PHONE)), "the cooled phone blew anyway");
                ctx.complete();
            });
        });
    }

    /** Playing alone: /spytech dummy makes someone to hack, and dummy give hands your camera over. */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void dummiesGiveYouSomethingToHack(TestContext ctx) {
        fastConfig();
        FakePlayer hacker = player(ctx, "Hacker", new BlockPos(1, 1, 1));
        give(hacker, SpyItems.GHOSTNET_CHIP);
        var server = ctx.getWorld().getServer();
        var source = hacker.getCommandSource().withLevel(2).withSilent();

        server.getCommandManager().executeWithPrefix(source, "spytech dummy");
        ServerPlayerEntity dummy = ctx.getWorld().getPlayers().stream()
                .filter(p -> p.getGameProfile().getName().startsWith("Dummy")).findFirst().orElse(null);
        ctx.assertTrue(dummy != null, "no dummy appeared");
        ctx.assertTrue(dummy.getMainHandStack().isOf(PhoneItems.PHONE), "the dummy has no phone");
        String bug = refusal(() -> hack(hacker, "player", dummy.getUuidAsString(), "bug"));
        ctx.assertTrue(bug.equals("none"), "bugging the dummy was " + bug);

        String camera = cameraId(ctx, new BlockPos(1, 2, 4), hacker);
        String mine = refusal(() -> hack(hacker, "camera", camera, "jam"));
        ctx.assertTrue(mine.equals("yours"), "hacking your own camera was " + mine);
        hacker.lookAt(EntityAnchorArgumentType.EntityAnchor.EYES, Vec3d.ofCenter(ctx.getAbsolutePos(new BlockPos(1, 2, 4))));
        server.getCommandManager().executeWithPrefix(source, "spytech dummy give");
        TechData.Device device = TechData.get(server).find(camera);
        ctx.assertTrue(device != null && device.owner.equals(SpyCommands.DUMMY_OWNER), "the camera wasn't given away");
        String given = refusal(() -> hack(hacker, "camera", camera, "jam"));
        ctx.assertTrue(given.equals("none"), "hacking the given camera was " + given);

        server.getCommandManager().executeWithPrefix(source, "spytech dummy remove");
        ctx.assertTrue(dummy.isRemoved(), "the dummy wasn't removed");
        ctx.complete();
    }

    /** Iron doors can't be opened by hand, but GhostNet opens them, and a lock holds them shut. */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void ironDoorsOpenAndLock(TestContext ctx) {
        fastConfig();
        FakePlayer hacker = player(ctx, "Hacker", new BlockPos(1, 1, 1));
        give(hacker, SpyItems.GHOSTNET_CHIP);
        BlockPos door = new BlockPos(1, 1, 5);
        ctx.setBlockState(door, Blocks.IRON_DOOR.getDefaultState());
        ctx.setBlockState(door.up(), Blocks.IRON_DOOR.getDefaultState()
                .with(net.minecraft.block.DoorBlock.HALF, net.minecraft.block.enums.DoubleBlockHalf.UPPER));
        BlockPos abs = ctx.getAbsolutePos(door);
        String id = Doors.id(ctx.getWorld(), abs);

        JsonObject scan = SpyServer.dispatch(hacker, "scan", new JsonObject());
        boolean listed = false;
        for (var t : scan.getAsJsonArray("targets")) {
            listed |= t.getAsJsonObject().get("id").getAsString().equals(id);
        }
        ctx.assertTrue(listed, "the scan didn't find the iron door: " + scan);

        int ticks = hack(hacker, "door", id, "open").get("ticks").getAsInt();
        ctx.runAtTick(ticks + 3, () -> {
            ctx.assertTrue(Doors.isOpen(ctx.getWorld().getBlockState(abs)), "the door didn't open");
            int lockTicks = hack(hacker, "door", id, "close").get("ticks").getAsInt();
            ctx.runAtTick(ticks + lockTicks + 6, () -> {
                ctx.assertFalse(Doors.isOpen(ctx.getWorld().getBlockState(abs)), "the door didn't close");
                int t3 = hack(hacker, "door", id, "lock").get("ticks").getAsInt();
                ctx.runAtTick(ticks + lockTicks + t3 + 9, () -> {
                    ctx.assertTrue(Doors.lockSeconds(id) > 0, "the door isn't locked");
                    // Someone opens it anyway (a button, say): it slams shut again.
                    var state = ctx.getWorld().getBlockState(abs);
                    ((net.minecraft.block.DoorBlock) state.getBlock()).setOpen(null, ctx.getWorld(), state, abs, true);
                    ctx.runAtTick(ticks + lockTicks + t3 + 13, () -> {
                        ctx.assertFalse(Doors.isOpen(ctx.getWorld().getBlockState(abs)), "the lock didn't hold");
                        Doors.unlock(id);
                        ctx.complete();
                    });
                });
            });
        });
    }
}
