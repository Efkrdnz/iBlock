package io.github.efkrdnz.blocktech.mixin.client;

import io.github.efkrdnz.blocktech.client.CameraFeed;
import net.minecraft.client.render.Camera;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.BlockView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * While a feed is up the view sits exactly at the lens: no eye height easing in from the
 * player's, and no third-person pull-back.
 */
@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow
    protected abstract void setRotation(float yaw, float pitch);

    @Shadow
    protected abstract void setPos(Vec3d pos);

    @Inject(method = "update", at = @At("TAIL"))
    private void blocktech$atLens(BlockView area, Entity focusedEntity, boolean thirdPerson, boolean inverseView,
                                  float tickDelta, CallbackInfo ci) {
        Entity pet = CameraFeed.following();
        if (pet != null) {
            setRotation(CameraFeed.petYaw(pet, tickDelta), pet.getPitch(tickDelta));
            setPos(CameraFeed.petLens(pet, tickDelta));
        } else if (CameraFeed.active()) {
            setRotation(CameraFeed.yaw(), CameraFeed.pitch());
            setPos(CameraFeed.lens());
        }
    }
}
