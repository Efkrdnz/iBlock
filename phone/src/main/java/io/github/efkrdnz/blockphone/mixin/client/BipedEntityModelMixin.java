package io.github.efkrdnz.blockphone.mixin.client;

import io.github.efkrdnz.blockphone.client.camera.SelfieCamera;
import io.github.efkrdnz.blockphone.client.handheld.OtherPhones;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Holds the selfie phone out at arm's length and looks into it; other players' phones up at the face. The player model copies the arm to the sleeve afterwards. */
@Mixin(BipedEntityModel.class)
public abstract class BipedEntityModelMixin {
    @Inject(method = "setAngles(Lnet/minecraft/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void blockphone$selfieArm(LivingEntity entity, float limbAngle, float limbDistance, float age,
                                      float headYaw, float headPitch, CallbackInfo ci) {
        if (SelfieCamera.isSelfieTaker(entity)) {
            SelfieCamera.pose((BipedEntityModel<?>) (Object) this, entity);
            return;
        }
        if (OtherPhones.isUp(entity)) {
            OtherPhones.pose((BipedEntityModel<?>) (Object) this, entity);
        }
        OtherPhones.aim((BipedEntityModel<?>) (Object) this, entity);
    }
}
