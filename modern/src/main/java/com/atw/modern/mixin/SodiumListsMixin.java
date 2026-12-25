//#only MC == 260401
package com.atw.modern.mixin;

import com.atw.modern.shaders.KeptShadow;
import java.util.Iterator;
import net.caffeinemc.mods.sodium.client.render.chunk.RenderSectionManager;
import net.caffeinemc.mods.sodium.client.render.chunk.lists.ChunkRenderList;
import net.caffeinemc.mods.sodium.client.render.chunk.lists.SortedRenderLists;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.DefaultTerrainRenderPasses;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Sodium keeps its draws while the list stays the same. Each slice needs its own, for {@link KeptShadow}. */
@Pseudo
@Mixin(value = RenderSectionManager.class, remap = false)
public abstract class SodiumListsMixin {
    @Unique
    private boolean atw$sliced;
    @Unique
    private int atw$sides = -1;

    @Shadow
    public abstract SortedRenderLists getRenderLists();

    @Inject(method = "prepareChunkRendering", at = @At("HEAD"))
    private void atw$fresh(CallbackInfo info) {
        if (!net.irisshaders.iris.shadows.ShadowRenderingState.areShadowsCurrentlyBeingRendered()) return;
        boolean slicing = KeptShadow.slicing();
        int sides = com.atw.modern.shaders.SunSides.facing();
        if (!slicing && !atw$sliced && sides == atw$sides) return;
        atw$sides = sides;
        atw$sliced = slicing;
        for (Iterator<ChunkRenderList> lists = getRenderLists().iterator(false); lists.hasNext(); ) {
            var region = lists.next().getRegion();
            region.clearCachedBatchFor(DefaultTerrainRenderPasses.SOLID);
            region.clearCachedBatchFor(DefaultTerrainRenderPasses.CUTOUT);
        }
    }
}
