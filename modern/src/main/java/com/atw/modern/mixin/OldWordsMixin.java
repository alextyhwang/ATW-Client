//#only MC == 12111
package com.atw.modern.mixin;

import com.atw.modern.shaders.FullWords;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollection;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.state.CameraRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Words of the world, for {@link FullWords}. */
@Mixin(SubmitNodeCollection.class)
public class OldWordsMixin {
    @Inject(method = "submitNameTag", at = @At("HEAD"), cancellable = true)
    private void atw$name(PoseStack pose, Vec3 at, int offset, Component name, boolean through, int light, double far, CameraRenderState camera, CallbackInfo info) {
        SubmitNodeStorage words = at == null ? null : FullWords.taking();
        if (words == null) return;
        FullWords.add(() -> words.submitNameTag(pose, at, offset, name, through, light, far, camera));
        info.cancel();
    }

    @Inject(method = "submitText", at = @At("HEAD"), cancellable = true)
    private void atw$text(PoseStack pose, float x, float y, FormattedCharSequence text, boolean shadow, Font.DisplayMode mode, int light, int color, int back, int outline, CallbackInfo info) {
        SubmitNodeStorage words = FullWords.taking();
        if (words == null) return;
        FullWords.add(() -> words.submitText(pose, x, y, text, shadow, mode, light, color, back, outline));
        info.cancel();
    }
}
