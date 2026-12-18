package io.github.efkrdnz.blocknpc.client;

import io.github.efkrdnz.blocknpc.NpcEntity;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.util.math.MathHelper;

/** A player's body, with the phone held to the ear, up in front of the face, or low to type on. */
public class NpcModel extends PlayerEntityModel<NpcEntity> {
    public NpcModel(ModelPart root, boolean slim) {
        super(root, slim);
    }

    @Override
    public void setAngles(NpcEntity npc, float limbAngle, float limbDistance, float age, float headYaw, float headPitch) {
        super.setAngles(npc, limbAngle, limbDistance, age, headYaw, headPitch);
        switch (npc.phonePose()) {
            case NONE -> {
                return;
            }
            case TEXTING -> {
                rightArm.pitch = -0.9F;
                rightArm.yaw = head.yaw * 0.5F - 0.35F;
                head.pitch = Math.max(head.pitch, 0.45F);
                hat.copyTransform(head);
            }
            case CALL -> {
                // Beside the head, so the face stays in view.
                rightArm.pitch = -2.55F + head.pitch * 0.5F;
                rightArm.yaw = head.yaw * 0.6F + 0.1F;
            }
            case VIDEO, PHOTO -> {
                rightArm.pitch = -MathHelper.HALF_PI + head.pitch;
                rightArm.yaw = head.yaw - 0.1F;
            }
        }
        rightArm.roll = 0;
        rightSleeve.copyTransform(rightArm);
    }
}
