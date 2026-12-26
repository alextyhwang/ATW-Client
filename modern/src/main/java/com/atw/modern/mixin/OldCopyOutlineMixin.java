//#only MC == 12111
package com.atw.modern.mixin;

import com.atw.modern.crowd.CopiesOld;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** For {@link CopiesOld}. */
@Mixin(targets = "net.minecraft.client.renderer.OutlineBufferSource$EntityOutlineGenerator")
public class OldCopyOutlineMixin implements CopiesOld.Outlined {
    @Shadow @Final private VertexConsumer delegate;
    @Shadow @Final private int color;
    @Override public VertexConsumer atw$to() { return delegate; }
    @Override public int atw$argb() { return color; }
}
