package io.github.efkrdnz.blockphone.mixin.client;

import net.minecraft.client.sound.Source;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The OpenAL source behind a playing sound (null until it has one). */
@Mixin(targets = "net.minecraft.client.sound.Channel$SourceManager")
public interface SourceManagerAccessor {
    @Accessor("source")
    @Nullable
    Source blockphone$source();
}
