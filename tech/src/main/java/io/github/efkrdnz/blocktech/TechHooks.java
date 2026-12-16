package io.github.efkrdnz.blocktech;

import io.github.efkrdnz.blocktech.server.TechData;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import net.minecraft.server.network.ServerPlayerEntity;

/**
 * Places where other add-ons can change how BlockTech behaves. Spy Tech uses them for hijacked
 * and jammed cameras. Each starts out doing nothing.
 */
public final class TechHooks {
    /** Server: may this player turn this camera even though it isn't theirs? */
    public static BiPredicate<ServerPlayerEntity, TechData.Device> canAim = (player, device) -> false;
    /** Server: are this camera's motion alerts silenced for now? Takes the device id. */
    public static Predicate<String> alertsMuted = id -> false;
    /** Client: is this camera's picture jammed for now? Takes the device id. */
    public static Predicate<String> feedJammed = id -> false;

    private TechHooks() {
    }
}
