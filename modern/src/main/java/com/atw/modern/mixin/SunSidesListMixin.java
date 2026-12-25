//#only MC == 260401
package com.atw.modern.mixin;

import com.atw.modern.shaders.Packs;
import com.atw.modern.shaders.SunSides;
import net.caffeinemc.mods.sodium.client.render.chunk.RenderSectionManager;
import net.caffeinemc.mods.sodium.client.render.chunk.region.RenderRegion;
import net.caffeinemc.mods.sodium.client.render.chunk.region.RenderRegionManager;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.DefaultTerrainRenderPasses;
import net.irisshaders.iris.shadows.ShadowRenderingState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Sodium keeps its draws while the list stays the same. They are made anew when the sun sees other sides, for {@link SunSides}. */
@Pseudo
@Mixin(value = RenderSectionManager.class, remap = false)
public class SunSidesListMixin {
    @Unique
    private int atw$sides = -1;

    @Shadow
    @Final
    private RenderRegionManager regions;

    @Inject(method = "prepareChunkRendering", at = @At("HEAD"))
    private void atw$fresh(CallbackInfo info) {
        if (!Packs.IRIS || !ShadowRenderingState.areShadowsCurrentlyBeingRendered()) return;
        int sides = SunSides.facing();
        if (sides == atw$sides) return;
        atw$sides = sides;
        // Also those out of view: they may come back with the draws of an older sun.
        for (RenderRegion region : regions.getLoadedRegions()) region.clearCachedBatchFor(DefaultTerrainRenderPasses.SOLID);
    }
}
