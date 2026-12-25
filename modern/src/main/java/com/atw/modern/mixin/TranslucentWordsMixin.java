//#only MC == 260401
package com.atw.modern.mixin;

import com.atw.modern.shaders.FullSize;
import com.atw.modern.shaders.WordList;
import net.minecraft.client.renderer.feature.phase.TranslucentFeatureRenderPhase;
import net.minecraft.client.renderer.feature.submit.TranslucentSubmit;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Names that Lunar and other mods put into Minecraft's list themselves, for {@link FullSize}. */
@Mixin(TranslucentFeatureRenderPhase.class)
public class TranslucentWordsMixin implements WordList {
    @Unique
    private int atw$kind;

    @Override
    public void atw$holds(int kind) { atw$kind = kind; }

    @Inject(method = "submit(Lnet/minecraft/client/renderer/feature/submit/TranslucentSubmit;)V", at = @At("HEAD"), cancellable = true)
    private void atw$take(TranslucentSubmit node, CallbackInfo info) {
        if (atw$kind != 0 && FullSize.took(atw$kind, node)) info.cancel();
    }
}
