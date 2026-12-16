package io.github.efkrdnz.blockcasino.client;

import net.minecraft.client.model.Dilation;
import net.minecraft.client.model.ModelData;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.model.ModelPartBuilder;
import net.minecraft.client.model.ModelPartData;
import net.minecraft.client.model.ModelTransform;
import net.minecraft.client.model.TexturedModelData;

/**
 * A villager with two free arms, for the blackjack dealer. Head, hat, nose, body and coat are
 * the vanilla villager's, so the vanilla textures fit; the folded arms are split into two
 * sleeves (the textures' sleeve boxes) with a hand at the end of each, taken from the skin of
 * the folded hands. Legs are left out: they are always behind the table.
 */
final class DealerModel {
    final ModelPart root;
    final ModelPart head;
    final ModelPart body;
    final ModelPart rightArm;
    final ModelPart leftArm;
    final ModelPart rightHand;
    final ModelPart leftHand;

    /** Where the shoulders turn, in model pixels; the arms hang down 8 from there, the hands 3 more. */
    static final float SHOULDER_Y = 2;
    static final float SHOULDER_X = 6;
    static final float ARM_LENGTH = 10.5f;

    DealerModel() {
        root = data().createModel();
        head = root.getChild("head");
        body = root.getChild("body");
        rightArm = root.getChild("right_arm");
        leftArm = root.getChild("left_arm");
        rightHand = rightArm.getChild("hand");
        leftHand = leftArm.getChild("hand");
    }

    private static TexturedModelData data() {
        ModelData data = new ModelData();
        ModelPartData root = data.getRoot();
        ModelPartData head = root.addChild("head",
                ModelPartBuilder.create().uv(0, 0).cuboid(-4, -10, -4, 8, 10, 8), ModelTransform.NONE);
        ModelPartData hat = head.addChild("hat",
                ModelPartBuilder.create().uv(32, 0).cuboid(-4, -10, -4, 8, 10, 8, new Dilation(0.51f)), ModelTransform.NONE);
        hat.addChild("hat_rim",
                ModelPartBuilder.create().uv(30, 47).cuboid(-8, -8, -6, 16, 16, 1), ModelTransform.rotation((float) (-Math.PI / 2), 0, 0));
        head.addChild("nose",
                ModelPartBuilder.create().uv(24, 0).cuboid(-1, -1, -6, 2, 4, 2), ModelTransform.pivot(0, -2, 0));
        ModelPartData body = root.addChild("body",
                ModelPartBuilder.create().uv(16, 20).cuboid(-4, 0, -3, 8, 12, 6), ModelTransform.NONE);
        body.addChild("jacket",
                ModelPartBuilder.create().uv(0, 38).cuboid(-4, 0, -3, 8, 20, 6, new Dilation(0.5f)), ModelTransform.NONE);
        ModelPartData right = root.addChild("right_arm",
                ModelPartBuilder.create().uv(44, 22).cuboid(-2, -2, -2, 4, 8, 4), ModelTransform.pivot(-SHOULDER_X, SHOULDER_Y, 0));
        right.addChild("hand",
                ModelPartBuilder.create().uv(40, 38).cuboid(-1.5f, 6, -1.5f, 3, 3, 3), ModelTransform.NONE);
        ModelPartData left = root.addChild("left_arm",
                ModelPartBuilder.create().uv(44, 22).mirrored().cuboid(-2, -2, -2, 4, 8, 4), ModelTransform.pivot(SHOULDER_X, SHOULDER_Y, 0));
        left.addChild("hand",
                ModelPartBuilder.create().uv(40, 38).mirrored().cuboid(-1.5f, 6, -1.5f, 3, 3, 3), ModelTransform.NONE);
        return TexturedModelData.of(data, 64, 64);
    }
}
