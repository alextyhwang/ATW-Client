//#only MC >= 260300
package com.atw.modern.mixin;

import com.atw.modern.crowd.Copies;
//#if MC >= 260400
import com.mojang.blaze3d.pipeline.RenderPipeline;
//#else
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
//#endif
import java.util.Optional;
import net.minecraft.client.renderer.ShaderDefines;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** For {@link Copies}. */
@Mixin(RenderPipeline.Builder.class)
public class CopyDefineMixin implements Copies.DefineAccess {
    @Shadow private Optional<ShaderDefines.Builder> definesBuilder;

    @Override public void atw$define(String key, String value) {
        if (definesBuilder.isEmpty()) definesBuilder = Optional.of(ShaderDefines.builder());
        definesBuilder.get().define(key, value);
    }
}
