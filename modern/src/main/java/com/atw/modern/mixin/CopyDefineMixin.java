//#only MC == 260401
package com.atw.modern.mixin;

import com.atw.modern.crowd.Copies;
import com.mojang.blaze3d.pipeline.RenderPipeline;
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
