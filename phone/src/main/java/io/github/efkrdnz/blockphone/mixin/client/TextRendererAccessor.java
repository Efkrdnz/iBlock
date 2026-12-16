package io.github.efkrdnz.blockphone.mixin.client;

import java.util.function.Function;
import net.minecraft.client.font.FontStorage;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Reuse Minecraft's resource-reload-aware font lookup, never a cached atlas. */
@Mixin(TextRenderer.class)
public interface TextRendererAccessor {
    @Accessor("fontStorageAccessor")
    Function<Identifier, FontStorage> blockphone$fontStorageAccessor();
}
