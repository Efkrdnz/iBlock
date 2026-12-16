package io.github.efkrdnz.blocktech.mixin.client;

import io.github.efkrdnz.blocktech.client.CameraFeed;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.WorldRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * The game never draws your own character unless the view is your own. A security camera
 * isn't you, so while a feed is up you show up on it like anyone else.
 *
 * The check is {@code entity instanceof ClientPlayerEntity}. It is matched with a class
 * literal, not a "classValue=..." string, because the build remaps class literals to the
 * names a real game uses but leaves strings alone: with a string, a built jar finds no
 * target and the game crashes at startup.
 *
 * {@code require = 0}: renderer mods (such as Sodium) may rework this part of the game. If
 * the check is gone, you just don't show up on feeds; the game must still start.
 */
@Mixin(WorldRenderer.class)
public class WorldRendererMixin {
    @ModifyConstant(method = "render", constant = @Constant(classValue = ClientPlayerEntity.class),
            require = 0)
    private boolean blocktech$showYourselfOnCamera(Object entity, Class<?> type) {
        return type.isInstance(entity) && !CameraFeed.active();
    }
}
