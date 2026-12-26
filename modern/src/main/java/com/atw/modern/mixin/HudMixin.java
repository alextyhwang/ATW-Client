package com.atw.modern.mixin;

import com.atw.modern.Atw;
import com.atw.modern.game.Canvas;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//#if MC >= 260200
import net.minecraft.client.gui.Hud;
//#else
import net.minecraft.client.gui.Gui;
//#endif
//#if MC >= 260100
import net.minecraft.client.gui.GuiGraphicsExtractor;
//#elif MC >= 12000
import net.minecraft.client.gui.GuiGraphics;
//#else
import com.mojang.blaze3d.vertex.PoseStack;
//#endif
//#if MC >= 12100 && MC < 260400
import net.minecraft.client.DeltaTracker;
//#endif

//#if MC >= 260200
@Mixin(Hud.class)
//#else
@Mixin(Gui.class)
//#endif
public class HudMixin {
    //#if MC >= 260400
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void atw$hud(GuiGraphicsExtractor g, CallbackInfo info) {
        Atw.hud(new Canvas(g), g.partialTicks());
    }
    //#elif MC >= 260200
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void atw$hud(GuiGraphicsExtractor g, DeltaTracker time, CallbackInfo info) {
        Atw.hud(new Canvas(g), time.getGameTimeDeltaPartialTick(false));
    }
    //#elif MC >= 260100
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void atw$hud(GuiGraphicsExtractor g, DeltaTracker time, CallbackInfo info) {
        Atw.hud(new Canvas(g), time.getGameTimeDeltaPartialTick(false));
    }
    //#elif MC >= 12100
    @Inject(method = "render", at = @At("TAIL"))
    private void atw$hud(GuiGraphics g, DeltaTracker time, CallbackInfo info) {
        Atw.hud(new Canvas(g), time.getGameTimeDeltaPartialTick(false));
    }
    //#elif MC >= 12000
    @Inject(method = "render", at = @At("TAIL"))
    private void atw$hud(GuiGraphics g, float partial, CallbackInfo info) {
        Atw.hud(new Canvas(g), partial);
    }
    //#else
    @Inject(method = "render", at = @At("TAIL"))
    private void atw$hud(PoseStack g, float partial, CallbackInfo info) {
        Atw.hud(new Canvas(g), partial);
    }
    //#endif

    // The map comes right after what lies over the eyes (vignette, spyglass). Lunar has the rest of this class drawn into a picture it shows for 50 ms, but these in every frame.
    //#if MC >= 260400
    @Inject(method = "extractCameraOverlays", at = @At("TAIL"))
    private void atw$map(GuiGraphicsExtractor g, CallbackInfo info) {
        Atw.fresh(new Canvas(g), g.partialTicks());
    }
    //#elif MC >= 260100
    @Inject(method = "extractCameraOverlays", at = @At("TAIL"))
    private void atw$map(GuiGraphicsExtractor g, DeltaTracker time, CallbackInfo info) {
        Atw.fresh(new Canvas(g), time.getGameTimeDeltaPartialTick(false));
    }
    //#elif MC >= 12100
    @Inject(method = "renderCameraOverlays", at = @At("TAIL"))
    private void atw$map(GuiGraphics g, DeltaTracker time, CallbackInfo info) {
        Atw.fresh(new Canvas(g), time.getGameTimeDeltaPartialTick(false));
    }
    //#elif MC >= 12005
    @Inject(method = "renderCameraOverlays", at = @At("TAIL"))
    private void atw$map(GuiGraphics g, float partial, CallbackInfo info) {
        Atw.fresh(new Canvas(g), partial);
    }
    //#else
    @Inject(method = "renderVignette", at = @At("TAIL"))
    private void atw$afterVignette(CallbackInfo info) {
        com.atw.modern.game.MapTurn.after(false);
    }
    //#if MC >= 11700
    @Inject(method = "renderSpyglassOverlay", at = @At("TAIL"))
    private void atw$afterSpyglass(CallbackInfo info) {
        com.atw.modern.game.MapTurn.after(true);
    }
    //#endif
    //#endif

    /** The big map has the player's arrow where the crosshair would be. */
    //#if MC >= 260100
    @Inject(method = "extractCrosshair", at = @At("HEAD"), cancellable = true)
    //#else
    @Inject(method = "renderCrosshair", at = @At("HEAD"), cancellable = true)
    //#endif
    private void atw$crosshair(CallbackInfo info) {
        if (Atw.minimap.covers) info.cancel();
    }
}
