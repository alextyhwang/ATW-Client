//#only MC >= 11800
package com.atw.modern.mixin;

import com.atw.modern.feature.Outline;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Entities in a part of the world that was never in view are skipped, by the game and by Sodium. Players with an outline are not. */
@Mixin(LevelRenderer.class)
public class SectionCullMixin {
    //#if MC >= 260300
    @Inject(method = "isSectionCompiledAndVisible", at = @At("RETURN"), cancellable = true)
    private void atw$unbuilt(BlockPos at, long time, CallbackInfoReturnable<Boolean> info) {
    //#elif MC >= 12111
    @Inject(method = "isSectionCompiledAndVisible", at = @At("RETURN"), cancellable = true)
    private void atw$unbuilt(BlockPos at, CallbackInfoReturnable<Boolean> info) {
    //#elif MC >= 12002
    @Inject(method = "isSectionCompiled", at = @At("RETURN"), cancellable = true)
    private void atw$unbuilt(BlockPos at, CallbackInfoReturnable<Boolean> info) {
    //#else
    @Inject(method = "isChunkCompiled", at = @At("RETURN"), cancellable = true)
    private void atw$unbuilt(BlockPos at, CallbackInfoReturnable<Boolean> info) {
    //#endif
        if (!info.getReturnValue() && Outline.askedAt(at)) info.setReturnValue(true);
    }
}
