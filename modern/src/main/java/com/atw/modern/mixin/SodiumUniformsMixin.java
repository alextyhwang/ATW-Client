//#only MC == 260401
package com.atw.modern.mixin;

import com.atw.modern.shaders.KeptShadow;
import net.caffeinemc.mods.sodium.client.render.chunk.ChunkRenderMatrices;
import net.caffeinemc.mods.sodium.client.render.chunk.UniformBufferManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** The ground's own matrix, for {@link KeptShadow}. */
@Pseudo
@Mixin(value = UniformBufferManager.class, remap = false)
public class SodiumUniformsMixin {
    @ModifyVariable(method = "update", at = @At("HEAD"), argsOnly = true)
    private ChunkRenderMatrices atw$matrices(ChunkRenderMatrices given) {
        return KeptShadow.matrices((UniformBufferManager) (Object) this, given);
    }
}
