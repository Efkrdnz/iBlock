package io.github.efkrdnz.spytech.server;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import io.github.efkrdnz.spytech.SpyTech;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Server settings, in config/spytech.json. The file is written with the defaults the first
 * time the game starts; edit it and restart to change them.
 */
public final class SpyConfig {
    /** How far away a hack reaches, in blocks. */
    public double range = 32;
    /** Seconds to plant a bug in a phone. */
    public double bugSeconds = 4;
    /** Seconds to hijack a camera or tap a MinePro. */
    public double hijackSeconds = 3;
    /** Seconds to jam a camera. */
    public double jamSeconds = 2;
    /** Seconds to make a printer print junk. */
    public double junkSeconds = 2;
    /** How much longer hacks take against a player carrying a Firewall Chip. */
    public double firewallSlowdown = 2.5;
    /** Whether someone carrying a Firewall Chip can fight a hack (or an overheating phone) in a mini-game. */
    public boolean firewallGames = true;
    /** Seconds a phone that threw a hacker out can't be hacked by anyone. */
    public double firewallLockoutSeconds = 60;
    /** Also deal the old arcade-style firewall games (Brick it up, Squash, Honeypot), kept in a stash. */
    public boolean firewallArcade = false;
    /** Minutes a hijacked camera or tapped MinePro stays yours. */
    public double accessMinutes = 3;
    /** Minutes a jammed camera shows only static and sends no alerts. */
    public double jamMinutes = 2;
    /** Seconds between two phone scans. */
    public double scanCooldownSeconds = 30;
    /**
     * Whether GhostNet needs a jailbroken phone: you use up a GhostNet Chip to jailbreak
     * yours before the app appears. When false, everyone has GhostNet (hacks still need a chip).
     */
    public boolean requireJailbreak = true;
    /** Whether players' phones can be hacked at all (cameras and printers always can). */
    public boolean hackPlayers = true;
    /** Whether doors, trapdoors and fence gates (iron ones too) can be opened, closed and locked. */
    public boolean hackDoors = true;
    /** Seconds to open, close or unlock a door. */
    public double doorSeconds = 1.5;
    /** Seconds to lock a door. */
    public double lockSeconds = 3;
    /** Minutes a locked door stays as it is, whatever buttons, levers or hands do. */
    public double lockMinutes = 2;

    /** Whether devices and phones can be made to self-destruct. */
    public boolean selfDestruct = true;
    /** Whether bugged phones can be made to overheat and blow up (needs selfDestruct). */
    public boolean overloadPhones = true;
    /** Seconds of hacking to set off a self-destruct. */
    public double overloadSeconds = 5;
    /** Seconds a device sparks and beeps before it blows. */
    public double fuseSeconds = 3;
    /** Seconds a phone overheats before it blows: time to throw it away. */
    public double phoneFuseSeconds = 4;
    /** How big the bangs are (TNT is 4). */
    public double overloadPower = 2.5;
    public double phoneBlastPower = 2;
    public double mineProPower = 1.5;
    /** Whether self-destructing devices and phones break blocks around them. MinePros never do. */
    public boolean overloadBreaksBlocks = true;
    /** Most pages a paper storm prints. */
    public int stormPages = 16;

    /** Whether satellite strikes can be called in at all. */
    public boolean satelliteStrikes = true;
    /** Whether a strike breaks blocks. When false it still hurts whoever stands in it. */
    public boolean strikeBreaksBlocks = true;
    /** How far from you a strike can land, in blocks. */
    public double strikeRange = 160;
    /** The smallest and largest blast radius, in blocks. */
    public int strikeMinRadius = 3;
    public int strikeMaxRadius = 12;
    /** Seconds between calling in a strike and the impact; everyone near is warned. */
    public double strikeWarningSeconds = 6;
    /** Minutes before your uplink can fire again. */
    public double strikeCooldownMinutes = 10;
    /** Damage at the centre of the blast (a player has 20 health); less towards the edge. */
    public double strikeDamage = 40;

    private static SpyConfig current = new SpyConfig();

    public static SpyConfig get() {
        return current;
    }

    /** For tests: use these settings until the next load. */
    public static void set(SpyConfig config) {
        current = config;
    }

    public static void load() {
        Path file = FabricLoader.getInstance().getConfigDir().resolve("spytech.json");
        Gson gson = new GsonBuilder().setPrettyPrinting().create();
        try {
            if (Files.exists(file)) {
                SpyConfig read = gson.fromJson(Files.readString(file), SpyConfig.class);
                if (read != null) {
                    current = read;
                }
            }
            Files.writeString(file, gson.toJson(current));
        } catch (IOException | RuntimeException e) {
            SpyTech.LOGGER.warn("Couldn't read {}, using the default settings", file, e);
        }
    }

    public int ticks(double seconds) {
        return Math.max(1, (int) Math.round(seconds * 20));
    }
}
