package io.github.efkrdnz.blocknpc.client;

import io.github.efkrdnz.blocknpc.NpcEntity;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.MobEntityRenderer;
import net.minecraft.client.render.entity.feature.HeldItemFeatureRenderer;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.client.util.DefaultSkinHelper;
import net.minecraft.client.util.SkinTextures;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;

/** Draws NPCs as players, in the same default skin as their face on the phone. */
public class NpcRenderer extends MobEntityRenderer<NpcEntity, NpcModel> {
    private static final float PLAYER_SCALE = 0.9375F;
    private final NpcModel wide;
    private final NpcModel slim;

    public NpcRenderer(EntityRendererFactory.Context context) {
        super(context, new NpcModel(context.getPart(EntityModelLayers.PLAYER), false), 0.5F);
        wide = model;
        slim = new NpcModel(context.getPart(EntityModelLayers.PLAYER_SLIM), true);
        addFeature(new HeldItemFeatureRenderer<>(this, context.getHeldItemRenderer()));
    }

    private static SkinTextures skin(NpcEntity npc) {
        return DefaultSkinHelper.getSkinTextures(npc.npcId());
    }

    @Override
    public void render(NpcEntity npc, float yaw, float tickDelta, MatrixStack matrices, VertexConsumerProvider consumers, int light) {
        model = skin(npc).model() == SkinTextures.Model.SLIM ? slim : wide;
        super.render(npc, yaw, tickDelta, matrices, consumers, light);
    }

    @Override
    protected void scale(NpcEntity npc, MatrixStack matrices, float amount) {
        matrices.scale(PLAYER_SCALE, PLAYER_SCALE, PLAYER_SCALE);
    }

    @Override
    public Identifier getTexture(NpcEntity npc) {
        return skin(npc).texture();
    }
}
