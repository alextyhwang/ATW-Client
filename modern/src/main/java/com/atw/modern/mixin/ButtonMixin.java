package com.atw.modern.mixin;

import com.atw.modern.game.Canvas;
import com.atw.rebrand.skin.GameButtons;
import net.minecraft.client.gui.components.AbstractWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//#if MC >= 260100
import net.minecraft.client.gui.GuiGraphicsExtractor;
//#elif MC >= 12000
import net.minecraft.client.gui.GuiGraphics;
//#else
import com.mojang.blaze3d.vertex.PoseStack;
//#endif
//#if MC >= 12111
import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.components.AbstractButton;
//#elif MC >= 11904
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractButton;
//#else
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiComponent;
//#endif

/** Buttons and cycle buttons. What a kind of button adds, such as an icon, is still drawn on top. */
//#if MC >= 11904
@Mixin(AbstractButton.class)
//#else
@Mixin(AbstractWidget.class)
//#endif
public abstract class ButtonMixin {
    //#if MC >= 260100
    @Inject(method = "extractDefaultSprite", at = @At("HEAD"), cancellable = true)
    private void atw$body(GuiGraphicsExtractor g, CallbackInfo info) {
        if (GameButtons.body(new Canvas(g), (AbstractWidget) (Object) this)) info.cancel();
    }

    @Inject(method = "extractDefaultLabel", at = @At("HEAD"), cancellable = true)
    private void atw$label(ActiveTextCollector to, CallbackInfo info) {
        if (GameButtons.label((AbstractWidget) (Object) this)) info.cancel();
    }
    //#elif MC >= 12111
    @Inject(method = "renderDefaultSprite", at = @At("HEAD"), cancellable = true)
    private void atw$body(GuiGraphics g, CallbackInfo info) {
        if (GameButtons.body(new Canvas(g), (AbstractWidget) (Object) this)) info.cancel();
    }

    @Inject(method = "renderDefaultLabel", at = @At("HEAD"), cancellable = true)
    private void atw$label(ActiveTextCollector to, CallbackInfo info) {
        if (GameButtons.label((AbstractWidget) (Object) this)) info.cancel();
    }
    //#elif MC >= 12000
    @Shadow
    public abstract void renderString(GuiGraphics g, Font font, int color);

    @Inject(method = "renderWidget", at = @At("HEAD"), cancellable = true)
    private void atw$body(GuiGraphics g, int mx, int my, float partial, CallbackInfo info) {
        AbstractWidget button = (AbstractWidget) (Object) this;
        Canvas canvas = new Canvas(g);
        if (!GameButtons.body(canvas, button)) return;
        renderString(g, Minecraft.getInstance().font, button.active ? -1 : 0xFFA0A0A0);
        if (button.isHovered()) canvas.pointer(button.isActive(), false);
        info.cancel();
    }

    @Inject(method = "renderString", at = @At("HEAD"), cancellable = true)
    private void atw$label(GuiGraphics g, Font font, int color, CallbackInfo info) {
        if (GameButtons.label((AbstractWidget) (Object) this)) info.cancel();
    }
    //#elif MC >= 11904
    @Shadow
    public abstract void renderString(PoseStack g, Font font, int color);

    @Inject(method = "renderWidget", at = @At("HEAD"), cancellable = true)
    private void atw$body(PoseStack g, int mx, int my, float partial, CallbackInfo info) {
        AbstractWidget button = (AbstractWidget) (Object) this;
        if (!GameButtons.body(new Canvas(g), button)) return;
        renderString(g, Minecraft.getInstance().font, button.active ? -1 : 0xFFA0A0A0);
        info.cancel();
    }

    @Inject(method = "renderString", at = @At("HEAD"), cancellable = true)
    private void atw$label(PoseStack g, Font font, int color, CallbackInfo info) {
        if (GameButtons.label((AbstractWidget) (Object) this)) info.cancel();
    }
    //#else
    @Shadow
    protected abstract void renderBg(PoseStack g, Minecraft mc, int mx, int my);

    @Inject(method = "renderButton", at = @At("HEAD"), cancellable = true)
    private void atw$button(PoseStack g, int mx, int my, float partial, CallbackInfo info) {
        AbstractWidget button = (AbstractWidget) (Object) this;
        if (!GameButtons.body(new Canvas(g), button)) return;
        Minecraft mc = Minecraft.getInstance();
        // Some buttons draw more of the game's picture next and expect it to be chosen.
        //#if MC >= 11700
        com.mojang.blaze3d.systems.RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionTexShader);
        com.mojang.blaze3d.systems.RenderSystem.setShaderTexture(0, AbstractWidget.WIDGETS_LOCATION);
        //#else
        mc.getTextureManager().bind(AbstractWidget.WIDGETS_LOCATION);
        //#endif
        renderBg(g, mc, mx, my);
        if (!GameButtons.label(button))
            GuiComponent.drawCenteredString(g, mc.font, button.getMessage(), com.atw.modern.game.Mc.x(button) + button.getWidth() / 2, com.atw.modern.game.Mc.y(button) + (button.getHeight() - 8) / 2, button.active ? -1 : 0xFFA0A0A0);
        info.cancel();
    }
    //#endif
}
