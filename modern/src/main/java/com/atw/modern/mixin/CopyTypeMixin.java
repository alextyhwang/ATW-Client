//#only MC == 260401
package com.atw.modern.mixin;

import com.atw.modern.crowd.Copies;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** For {@link Copies}. */
@Mixin(RenderType.class)
public class CopyTypeMixin implements Copies.TypeAccess {
    @Shadow @Final private RenderPipeline nonOitPipeline;

    @Override public RenderPipeline atw$pipeline() { return nonOitPipeline; }
}
