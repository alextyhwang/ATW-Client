//#only MC == 12111
package com.atw.modern.mixin;

import com.atw.modern.crowd.CopiesOld;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The beginning and the end of a frame's world, for {@link CopiesOld}. */
@Mixin(LevelRenderer.class)
public class OldCopyFrameMixin {
    @Inject(method = "renderLevel", at = @At("HEAD"))
    private void atw$frame(CallbackInfo info) { CopiesOld.frame(); }

    @Inject(method = "renderLevel", at = @At("RETURN"))
    private void atw$done(CallbackInfo info) { CopiesOld.worldDone(); }
}
