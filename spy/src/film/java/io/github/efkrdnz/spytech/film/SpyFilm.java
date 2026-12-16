package io.github.efkrdnz.spytech.film;

import io.github.efkrdnz.blockphone.item.PhoneItems;
import io.github.efkrdnz.film.Film;
import io.github.efkrdnz.film.Scenes;
import io.github.efkrdnz.spytech.client.SatelliteScreen;
import io.github.efkrdnz.spytech.item.SpyItems;
import io.github.efkrdnz.spytech.server.Jailbreak;
import java.util.Map;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameMode;

/** Development only: films Spy Tech's clips. FILM_CLIP picks one (X7 by default). */
public class SpyFilm implements ClientModInitializer {
    private static volatile BlockPos target;

    @Override
    public void onInitializeClient() {
        Film.start("SpyFilm", Scenes.SEED, false, GameMode.SURVIVAL, Difficulty.PEACEFUL, Scenes::calmRules);
        switch (System.getenv().getOrDefault("FILM_CLIP", "X7")) {
            default -> x7();
        }
    }

    /** The middle of one of the satellite map's buttons: the Fire button (18 high) or the + button. */
    private static double[] mapButton(MinecraftClient client, boolean fire) {
        @SuppressWarnings("unchecked")
        Map<String, Runnable> buttons = (Map<String, Runnable>) Film.fieldOf(client.currentScreen, "buttons");
        double[] best = null;
        for (String key : buttons.keySet()) {
            String[] r = key.split(",");
            int x = Integer.parseInt(r[0]);
            int y = Integer.parseInt(r[1]);
            int w = Integer.parseInt(r[2]);
            int h = Integer.parseInt(r[3]);
            if (fire ? h == 18 : h == 14 && (best == null || x + w / 2.0 > best[0])) {
                best = new double[] {x + w / 2.0, y + h / 2.0};
            }
        }
        return best;
    }

    /** X7: aim a satellite strike at a village house, fire, and watch it land. */
    private static void x7() {
        Scenes.setUp(6000L);
        Film.server(server -> {
            var player = server.getPlayerManager().getPlayerList().get(0);
            Scenes.toVillageStreet(server, player);
            var inv = player.getInventory();
            inv.clear();
            inv.setStack(0, new ItemStack(PhoneItems.PHONE));
            inv.setStack(1, new ItemStack(SpyItems.GHOSTNET_CHIP));
            inv.setStack(2, new ItemStack(SpyItems.SATELLITE_UPLINK));
            inv.setStack(3, new ItemStack(SpyItems.GHOSTNET_CHIP));
            inv.selectedSlot = 0;
            Jailbreak.use(player, inv.getStack(1));
            target = Scenes.findHouse(server, 14, 30);
        });
        Film.waitUntil(() -> target != null, 6000);
        Scenes.waitForWorld();
        Film.run(() -> MinecraftClient.getInstance().setScreen(new SatelliteScreen(null)));
        Film.waitTicks(40);
        Film.moveTo(c -> new double[] {c.getWindow().getScaledWidth() * 0.45, c.getWindow().getScaledHeight() * 0.75}, 0);
        Film.showPointer(true);
        Film.record("X7");
        Film.waitTicks(12);
        // Tap the house on the map.
        Film.moveTo(c -> new double[] {
                (double) Film.invoke(c.currentScreen, "sx", new Class<?>[] {double.class}, target.getX() + 0.5),
                (double) Film.invoke(c.currentScreen, "sy", new Class<?>[] {double.class}, target.getZ() + 0.5)}, 16);
        Film.waitTicks(3);
        Film.tap();
        Film.waitTicks(10);
        // A bigger blast: + four times.
        Film.moveTo(c -> mapButton(c, false), 12);
        for (int i = 0; i < 4; i++) {
            Film.waitTicks(3);
            Film.tap();
            Film.waitTicks(4);
        }
        Film.waitTicks(4);
        Film.moveTo(c -> mapButton(c, true), 12);
        Film.waitTicks(4);
        Film.mark("fire");
        Film.tap();
        Film.waitTicks(12);
        Film.showPointer(false);
        // Hold the uplink instead of the phone, and watch from above the street, looking at the house.
        Film.key(org.lwjgl.glfw.GLFW.GLFW_KEY_3);
        Film.server(server -> {
            var player = server.getPlayerManager().getPlayerList().get(0);
            Vec3d house = Vec3d.ofCenter(target);
            Vec3d back = Vec3d.ofCenter(Scenes.streetBlock).subtract(house).normalize();
            Scenes.view(player, house.add(back.multiply(15)).add(0, 9, 0), house.add(0, -1, 0));
        });
        Film.waitTicks(112);
        Film.mark("impact");
        Film.waitTicks(80);
        Film.quit();
    }
}
