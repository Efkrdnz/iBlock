package io.github.efkrdnz.blockphone.mixin.client;

import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(GameRenderer.class)
public interface GameRendererAccessor {
    @Accessor("renderHand")
    boolean blockphone$renderHand();

    @Accessor("blockOutlineEnabled")
    boolean blockphone$blockOutlineEnabled();
}
