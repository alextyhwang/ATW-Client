//#only MC == 260401
package com.atw.modern.mixin;

import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.targets.RenderTargets;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Accessor;

/** For {@link com.atw.modern.shaders.FullSize}. */
@Pseudo
@Mixin(value = IrisRenderingPipeline.class, remap = false)
public interface IrisPipelineAccess {
    @Accessor("renderTargets") RenderTargets atw$targets();
}
