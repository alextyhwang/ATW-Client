//#only MC == 260401
package com.atw.modern.mixin;

import net.irisshaders.iris.shadows.ShadowCompositeRenderer;
import net.irisshaders.iris.shadows.ShadowRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Accessor;

/** For {@link com.atw.modern.shaders.KeptShadow}. */
@Pseudo
@Mixin(value = ShadowRenderer.class, remap = false)
public interface IrisShadowAccess {
    @Accessor("shouldRenderTerrain") boolean atw$ground();
    @Accessor("packHasVoxelization") boolean atw$voxels();
    @Accessor("shouldRenderDH") boolean atw$distant();
    @Accessor("compositeRenderer") ShadowCompositeRenderer atw$passes();
    @Accessor("sunPathRotation") float atw$rotation();
    @Accessor("intervalSize") float atw$interval();
    @Accessor("nearPlane") float atw$near();
    @Accessor("farPlane") float atw$far();
    @Accessor("halfPlaneLength") float atw$half();
    @Accessor("renderDistanceMultiplier") float atw$multiplier();
}
