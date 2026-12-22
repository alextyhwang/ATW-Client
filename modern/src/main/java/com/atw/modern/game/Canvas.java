package com.atw.modern.game;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
//#if MC >= 260100
import net.minecraft.client.gui.GuiGraphicsExtractor;
//#elif MC >= 12000
import net.minecraft.client.gui.GuiGraphics;
//#else
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.GuiComponent;
//#endif
//#if MC >= 260400
import net.minecraft.client.gui.GuiPipeline;
//#elif MC >= 12106
import net.minecraft.client.renderer.RenderPipelines;
//#elif MC >= 12102
import net.minecraft.client.renderer.RenderType;
//#endif
//#if MC >= 12111
import net.minecraft.resources.Identifier;
//#else
import net.minecraft.resources.ResourceLocation;
//#endif
//#if MC < 11700
import com.mojang.blaze3d.systems.RenderSystem;
//#elif MC < 12000
import com.mojang.blaze3d.systems.RenderSystem;
//#endif

/** Everything the client draws in two dimensions, the same on every Minecraft. */
public final class Canvas {
    //#if MC >= 260100
    private final GuiGraphicsExtractor g;

    public Canvas(GuiGraphicsExtractor g) {
        this.g = g;
    }
    //#elif MC >= 12000
    private final GuiGraphics g;

    public Canvas(GuiGraphics g) {
        this.g = g;
    }
    //#else
    private final PoseStack g;

    public Canvas(PoseStack g) {
        this.g = g;
    }
    //#endif

    private static Font font() {
        return Minecraft.getInstance().font;
    }

    public static int width() {
        return Minecraft.getInstance().getWindow().getGuiScaledWidth();
    }

    public static int height() {
        return Minecraft.getInstance().getWindow().getGuiScaledHeight();
    }

    public static double scale() {
        return Minecraft.getInstance().getWindow().getGuiScale();
    }

    public static int textWidth(String text) {
        return font().width(text);
    }

    public void fill(int x1, int y1, int x2, int y2, int argb) {
        //#if MC >= 12000
        g.fill(x1, y1, x2, y2, argb);
        //#else
        GuiComponent.fill(g, x1, y1, x2, y2, argb);
        //#endif
    }

    public void text(String text, int x, int y, int argb, boolean shadow) {
        //#if MC >= 260100
        g.text(font(), text, x, y, argb, shadow);
        //#elif MC >= 12000
        g.drawString(font(), text, x, y, argb, shadow);
        //#else
        if (shadow) font().drawShadow(g, text, x, y, argb);
        else font().draw(g, text, x, y, argb);
        //#endif
    }

    /** Part of a texture, stretched to w by h. The size of the whole texture is tw by th. */
    public void image(Object id, int x, int y, int w, int h, int u, int v, int uw, int vh, int tw, int th) {
        //#if MC >= 260400
        g.blit(GuiPipeline.TEXTURED, (Identifier) id, x, y, (float) u, (float) v, w, h, uw, vh, tw, th);
        //#elif MC >= 12111
        g.blit(RenderPipelines.GUI_TEXTURED, (Identifier) id, x, y, (float) u, (float) v, w, h, uw, vh, tw, th);
        //#elif MC >= 12106
        g.blit(RenderPipelines.GUI_TEXTURED, (ResourceLocation) id, x, y, (float) u, (float) v, w, h, uw, vh, tw, th);
        //#elif MC >= 12102
        g.blit(RenderType::guiTextured, (ResourceLocation) id, x, y, (float) u, (float) v, w, h, uw, vh, tw, th);
        //#elif MC >= 12000
        RenderSystemBlend.on();
        g.blit((ResourceLocation) id, x, y, w, h, (float) u, (float) v, uw, vh, tw, th);
        //#elif MC >= 11700
        RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionTexShader);
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.setShaderTexture(0, (ResourceLocation) id);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        GuiComponent.blit(g, x, y, w, h, u, v, uw, vh, tw, th);
        //#else
        RenderSystem.color4f(1, 1, 1, 1);
        Minecraft.getInstance().getTextureManager().bind((ResourceLocation) id);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        GuiComponent.blit(g, x, y, w, h, u, v, uw, vh, tw, th);
        //#endif
    }

    public void push() {
        //#if MC >= 12106
        g.pose().pushMatrix();
        //#elif MC >= 12000
        g.pose().pushPose();
        //#else
        g.pushPose();
        //#endif
    }

    public void pop() {
        //#if MC >= 12106
        g.pose().popMatrix();
        //#elif MC >= 12000
        g.pose().popPose();
        //#else
        g.popPose();
        //#endif
    }

    public void translate(double x, double y) {
        //#if MC >= 12106
        g.pose().translate((float) x, (float) y);
        //#elif MC >= 12000
        g.pose().translate(x, y, 0);
        //#else
        g.translate(x, y, 0);
        //#endif
    }

    public void scale(double x, double y) {
        //#if MC >= 12106
        g.pose().scale((float) x, (float) y);
        //#elif MC >= 12000
        g.pose().scale((float) x, (float) y, 1);
        //#else
        g.scale((float) x, (float) y, 1);
        //#endif
    }

    public void rotate(double radians) {
        //#if MC >= 12106
        g.pose().rotate((float) radians);
        //#elif MC >= 12000
        g.pose().mulPose(com.mojang.math.Axis.ZP.rotation((float) radians));
        //#elif MC >= 11903
        g.mulPose(com.mojang.math.Axis.ZP.rotation((float) radians));
        //#else
        g.mulPose(com.mojang.math.Vector3f.ZP.rotation((float) radians));
        //#endif
    }

    /** Everything drawn later lands on top, also on versions that sort by depth. */
    public void above() {
        //#if MC >= 12106
        g.nextStratum();
        //#elif MC >= 12000
        g.pose().translate(0, 0, 60);
        //#else
        g.translate(0, 0, 60);
        //#endif
    }

    /** In window coordinates. Newer versions move the area by the current drawing position, so that is set aside. */
    public void clip(int x1, int y1, int x2, int y2) {
        //#if MC >= 12106
        g.pose().pushMatrix();
        g.pose().identity();
        g.enableScissor(x1, y1, x2, y2);
        g.pose().popMatrix();
        //#elif MC >= 12000
        g.pose().pushPose();
        g.pose().setIdentity();
        g.enableScissor(x1, y1, x2, y2);
        g.pose().popPose();
        //#else
        double s = scale();
        int bottom = Minecraft.getInstance().getWindow().getHeight();
        RenderSystem.enableScissor((int) (x1 * s), (int) (bottom - y2 * s), (int) ((x2 - x1) * s), (int) ((y2 - y1) * s));
        //#endif
    }

    public void unclip() {
        //#if MC >= 12000
        g.disableScissor();
        //#else
        RenderSystem.disableScissor();
        //#endif
    }

    /** A straight line, as one turned rectangle. */
    public void line(double x1, double y1, double x2, double y2, double thick, int argb) {
        double dx = x2 - x1, dy = y2 - y1, length = Math.sqrt(dx * dx + dy * dy);
        if (length < 0.01 || length > 20000) return;
        push();
        translate(x1, y1);
        rotate(Math.atan2(dy, dx));
        scale(length / 16, thick / 2);
        fill(0, -1, 16, 1, argb);
        pop();
    }

    public void centered(String text, int x, int y, int argb, boolean shadow) {
        text(text, x - textWidth(text) / 2, y, argb, shadow);
    }

    //#if MC >= 12000 && MC < 12102
    private static final class RenderSystemBlend {
        static void on() {
            com.mojang.blaze3d.systems.RenderSystem.enableBlend();
            com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
        }
    }
    //#endif
}
