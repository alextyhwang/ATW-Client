//#only MC == 12111
package com.atw.modern.mixin;

import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.targets.RenderTargets;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Accessor;

/** For {@link com.atw.modern.shaders.FullWords}. */
@Pseudo
@Mixin(value = IrisRenderingPipeline.class, remap = false)
public interface IrisDepthAccess {
    @Accessor("renderTargets") RenderTargets atw$targets();
}
