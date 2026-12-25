//#only MC == 260401
package com.atw.modern.mixin;

import com.google.common.collect.ImmutableList;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.samplers.PackSamplers;
import net.irisshaders.iris.shadows.ShadowRenderTargets;
import net.irisshaders.iris.shadows.ShadowRenderer;
import net.irisshaders.iris.targets.ClearPass;
import net.irisshaders.iris.targets.RenderTargets;
import net.irisshaders.iris.uniforms.buffer.FrameUniforms;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Accessor;

/** For {@link com.atw.modern.shaders.KeptShadow}. */
@Pseudo
@Mixin(value = IrisRenderingPipeline.class, remap = false)
public interface IrisPipelineAccess {
    @Accessor("shadowRenderer") ShadowRenderer atw$shadows();
    @Accessor("shadowRenderTargets") ShadowRenderTargets atw$shadowTargets();
    @Accessor("shadowClearPasses") ImmutableList<ClearPass> atw$shadowClears();
    @Accessor("packSamplers") PackSamplers atw$samplers();
    @Accessor("renderTargets") RenderTargets atw$targets();
    @Accessor("frameUniforms") FrameUniforms atw$frameUniforms();
}
