package io.github.efkrdnz.blocktech.mixin.client;

import io.github.efkrdnz.blocktech.client.CameraFeed;
import net.minecraft.client.render.Frustum;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Looking out of a pet's MinePro, the pet itself isn't drawn: the lens would be inside its head. */
@Mixin(EntityRenderDispatcher.class)
public class EntityRenderDispatcherMixin {
    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    private <E extends Entity> void blocktech$hideWatchedPet(E entity, Frustum frustum, double x, double y, double z,
                                                             CallbackInfoReturnable<Boolean> cir) {
        if (entity == CameraFeed.following()) {
            cir.setReturnValue(false);
        }
    }
}
