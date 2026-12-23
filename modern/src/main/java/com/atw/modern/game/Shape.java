//#only MC >= 12106
package com.atw.modern.game;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
//#if MC >= 260400
import net.minecraft.client.gui.GuiPipeline;
//#elif MC >= 260300
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
//#else
import com.mojang.blaze3d.pipeline.RenderPipeline;
//#endif
//#if MC >= 260100
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
//#else
import net.minecraft.client.gui.render.state.GuiElementRenderState;
//#endif
import org.joml.Matrix3x2f;

/** A batch as the game keeps it until the interface is drawn. */
final class Shape implements GuiElementRenderState {
    private final float[] at;
    private final int[] colors;
    private final Matrix3x2f pose;
    private final TextureSetup texture;
    private final ScreenRectangle clip, bounds;
    /** Drawn with the shader of the angled map. */
    private final boolean diorama;

    Shape(Batch batch, Matrix3x2f pose, TextureSetup texture, ScreenRectangle clip) {
        this(batch, pose, texture, clip, false);
    }

    Shape(Batch batch, Matrix3x2f pose, TextureSetup texture, ScreenRectangle clip, boolean diorama) {
        this.diorama = diorama;
        at = java.util.Arrays.copyOf(batch.at, batch.corners * 4);
        colors = java.util.Arrays.copyOf(batch.colors, batch.corners);
        this.pose = pose;
        this.texture = texture;
        this.clip = clip;
        int left = (int) Math.floor(batch.left), top = (int) Math.floor(batch.top);
        ScreenRectangle all = new ScreenRectangle(left, top, (int) Math.ceil(batch.right) - left, (int) Math.ceil(batch.bottom) - top).transformMaxBounds(pose);
        bounds = clip == null ? all : clip.intersection(all);
    }

    @Override
    //#if MC >= 12109
    public void buildVertices(VertexConsumer out) {
    //#else
    public void buildVertices(VertexConsumer out, float depth) {
    //#endif
        for (int i = 0; i < colors.length; i++) {
            //#if MC >= 12109
            VertexConsumer corner = out.addVertexWith2DPose(pose, at[4 * i], at[4 * i + 1]);
            //#else
            VertexConsumer corner = out.addVertexWith2DPose(pose, at[4 * i], at[4 * i + 1], depth);
            //#endif
            if (texture != TextureSetup.noTexture()) corner = corner.setUv(at[4 * i + 2], at[4 * i + 3]);
            corner.setColor(colors[i]);
        }
    }

    @Override
    //#if MC >= 260400
    public GuiPipeline pipeline() {
        if (diorama) return Diorama.SHAPE;
        return texture == TextureSetup.noTexture() ? GuiPipeline.DEFAULT : GuiPipeline.TEXTURED;
    }
    //#else
    public RenderPipeline pipeline() {
        if (diorama) return Diorama.PIPELINE;
        return texture == TextureSetup.noTexture() ? net.minecraft.client.renderer.RenderPipelines.GUI : net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED;
    }
    //#endif

    @Override
    public TextureSetup textureSetup() {
        return texture;
    }

    @Override
    public ScreenRectangle scissorArea() {
        return clip;
    }

    @Override
    public ScreenRectangle bounds() {
        return bounds;
    }
}
