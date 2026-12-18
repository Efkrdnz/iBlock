package io.github.efkrdnz.blocknpc.mixin.client;

import io.github.efkrdnz.blocknpc.client.NpcCamera;
import net.minecraft.client.render.Frustum;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** An NPC's own arm and phone are not in the photo it takes. */
@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherMixin {
    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    private <E extends Entity> void blocknpc$hidePhotographer(E entity, Frustum frustum, double x, double y, double z,
                                                              CallbackInfoReturnable<Boolean> cir) {
        if (NpcCamera.isPhotographer(entity)) {
            cir.setReturnValue(false);
        }
    }
}
