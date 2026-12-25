//#only MC == 260401
package com.atw.modern.mixin;

import com.atw.modern.shaders.KeptShadow;
import com.atw.modern.shaders.SunSides;
import net.caffeinemc.mods.sodium.client.gpu.device.batch.MultiDrawBatch;
import net.caffeinemc.mods.sodium.client.render.chunk.data.SectionRenderDataStorage;
import net.caffeinemc.mods.sodium.client.render.chunk.data.SectionRenderDataUnsafe;
import net.caffeinemc.mods.sodium.client.render.chunk.region.RenderRegion;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.DefaultTerrainRenderPasses;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.TerrainRenderPass;
import net.caffeinemc.mods.sodium.client.render.viewport.CameraTransform;
import net.irisshaders.iris.shadows.ShadowRenderingState;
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

    /** Without the sides of solid blocks that the sun never sees, for {@link SunSides}. */
    @Redirect(method = "fillCommandBuffer", at = @At(value = "INVOKE", target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/data/SectionRenderDataUnsafe;getSliceMask(J)I"))
    private static int atw$sides(long mesh, MultiDrawBatch batch, RenderRegion region, SectionRenderDataStorage storage, ChunkRenderList list, CameraTransform camera, TerrainRenderPass pass) {
        int sides = SectionRenderDataUnsafe.getSliceMask(mesh);
        return pass == DefaultTerrainRenderPasses.SOLID && ShadowRenderingState.areShadowsCurrentlyBeingRendered() ? sides & SunSides.facing() : sides;
    }
}
