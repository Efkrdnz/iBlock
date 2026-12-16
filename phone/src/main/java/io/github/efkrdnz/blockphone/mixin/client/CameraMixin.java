package io.github.efkrdnz.blockphone.mixin.client;

import io.github.efkrdnz.blockphone.client.api.RemoteLens;
import io.github.efkrdnz.blockphone.client.camera.SelfieCamera;
import net.minecraft.client.render.Camera;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.BlockView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Moves the selfie camera to the phone held out in front of the player. */
@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow
    protected abstract void setPos(Vec3d pos);

    @Shadow
    protected abstract void setRotation(float yaw, float pitch);

    @Inject(method = "update", at = @At("TAIL"))
    private void blockphone$selfieView(BlockView area, Entity focusedEntity, boolean thirdPerson, boolean inverseView,
                                       float tickDelta, CallbackInfo ci) {
        if (thirdPerson && SelfieCamera.isSelfieTaker(focusedEntity)) {
            SelfieCamera.View view = SelfieCamera.place(area, focusedEntity, tickDelta);
            setRotation(view.yaw(), view.pitch());
            setPos(view.pos());
        } else if (thirdPerson && RemoteLens.isSubject(focusedEntity)) {
            // Someone else's front camera (a video call with a maid, say).
            SelfieCamera.View view = RemoteLens.place(focusedEntity, tickDelta);
            setRotation(view.yaw(), view.pitch());
            setPos(view.pos());
        }
    }
}
