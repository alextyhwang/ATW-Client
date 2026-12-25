//#only MC == 260401
package com.atw.modern.mixin;

import com.atw.modern.game.Mc;
import com.atw.modern.shaders.FullSize;
import com.atw.modern.shaders.Spot;
import com.atw.modern.shaders.WordList;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollection;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.phase.SimpleFeatureRenderPhase;
import net.minecraft.client.renderer.feature.phase.TranslucentFeatureRenderPhase;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Words of the world, for {@link FullSize}. */
@Mixin(SubmitNodeCollection.class)
public class WordsMixin {
    @Shadow
    @Final
    public TranslucentFeatureRenderPhase seeThrough;
    @Shadow
    @Final
    public SimpleFeatureRenderPhase nameTags;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void atw$lists(boolean oneList, TranslucentFeatureRenderPhase through, CallbackInfo info) {
        if (!oneList) ((WordList) nameTags).atw$holds(1);
        ((WordList) seeThrough).atw$holds(2);
    }

    @Inject(method = "submitNameTag", at = @At("HEAD"), cancellable = true)
    private void atw$name(PoseStack pose, Vec3 at, int offset, Component name, boolean through, int light, CameraRenderState camera, CallbackInfo info) {
        SubmitNodeStorage words = at == null ? null : FullSize.taking();
        if (words == null) return;
        Spot.name(pose, at, name);
        FullSize.add(() -> words.submitNameTag(pose, at, offset, name, through, light, camera));
        info.cancel();
    }

    @Inject(method = "submitText", at = @At("HEAD"), cancellable = true)
    private void atw$text(PoseStack pose, float x, float y, FormattedCharSequence text, boolean shadow, Font.DisplayMode mode, int light, int color, int back, int outline, CallbackInfo info) {
        SubmitNodeStorage words = FullSize.taking();
        if (words == null) return;
        Spot.word(new Matrix4f(pose.last().pose()), x, y, x + Mc.mc().font.width(text), y + 10);
        FullSize.add(() -> words.submitText(pose, x, y, text, shadow, mode, light, color, back, outline));
        info.cancel();
    }

    @Inject(method = "submitTextBackground", at = @At("HEAD"), cancellable = true)
    private void atw$back(PoseStack pose, float x0, float y0, float x1, float y1, int color, Font.DisplayMode mode, int light, CallbackInfo info) {
        SubmitNodeStorage words = FullSize.taking();
        if (words == null) return;
        Spot.word(new Matrix4f(pose.last().pose()), x0, y0, x1, y1);
        FullSize.add(() -> words.submitTextBackground(pose, x0, y0, x1, y1, color, mode, light));
        info.cancel();
    }
}
