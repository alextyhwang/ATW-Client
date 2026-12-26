//#only MC >= 260300
package com.atw.modern.mixin;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.feature.RenderTypeFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** For {@link com.atw.modern.crowd.Copies}. */
@Mixin(RenderTypeFeatureRenderer.class)
public interface CopyCornersAccess {
    @Invoker("getVertexBuilder") VertexConsumer atw$corners(RenderType type);
}
