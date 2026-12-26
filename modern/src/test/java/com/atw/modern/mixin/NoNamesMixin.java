//#only MC == 12111
package com.atw.modern.mixin;

import com.atw.modern.test.Bench;
import net.minecraft.client.renderer.feature.NameTagFeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Only in test jars: "lobby set com.atw.modern.test.Bench noNames true" leaves out the names above heads, Lunar's part of them too. What a cheaper way to draw them could bring at most. */
@Mixin(value = NameTagFeatureRenderer.class, priority = 500)
public class NoNamesMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void atw$none(CallbackInfo info) { if (Bench.noNames) info.cancel(); }
}
