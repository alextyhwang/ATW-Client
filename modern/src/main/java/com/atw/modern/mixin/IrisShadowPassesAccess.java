//#only MC == 260401
package com.atw.modern.mixin;

import com.google.common.collect.ImmutableList;
import net.irisshaders.iris.shadows.ShadowCompositeRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Accessor;

/** For {@link com.atw.modern.shaders.KeptShadow}. */
@Pseudo
@Mixin(value = ShadowCompositeRenderer.class, remap = false)
public interface IrisShadowPassesAccess {
    @Accessor("passes") ImmutableList<?> atw$passes();
}
