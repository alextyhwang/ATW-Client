//#only MC == 260401
package com.atw.modern.mixin;

import com.atw.modern.shaders.KeptShadow;
import net.caffeinemc.mods.sodium.client.util.iterator.ByteIterator;
import net.caffeinemc.mods.sodium.client.render.chunk.DefaultChunkRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.lists.ChunkRenderList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** A slice of the ground instead of all of it, for {@link KeptShadow}. */
@Pseudo
@Mixin(value = DefaultChunkRenderer.class, remap = false)
public class SodiumSliceMixin {
    @Redirect(method = "fillCommandBuffer", at = @At(value = "INVOKE", target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/lists/ChunkRenderList;sectionsWithGeometryIterator(Z)Lnet/caffeinemc/mods/sodium/client/util/iterator/ByteIterator;"))
    private static ByteIterator atw$slice(ChunkRenderList list, boolean water) {
        ByteIterator all = list.sectionsWithGeometryIterator(water);
        return water || !KeptShadow.slicing() ? all : KeptShadow.slice(list.getRegion(), all);
    }
}
