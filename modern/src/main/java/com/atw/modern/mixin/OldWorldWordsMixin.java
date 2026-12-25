//#only MC == 12111
package com.atw.modern.mixin;

import com.atw.modern.shaders.FullWords;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.state.LevelRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** When the world's words are handed in, for {@link FullWords}. */
@Mixin(LevelRenderer.class)
public class OldWorldWordsMixin {
    @Inject(method = "submitEntities", at = @At("HEAD"))
    private void atw$begin(CallbackInfo info) {
        FullWords.begin();
    }

    @Inject(method = "submitBlockEntities", at = @At("RETURN"))
    private void atw$collected(PoseStack pose, LevelRenderState state, SubmitNodeStorage storage, CallbackInfo info) {
        FullWords.collected(storage);
    }
}
