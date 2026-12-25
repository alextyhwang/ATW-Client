//#only MC == 260401
package com.atw.modern.shaders;

import com.atw.modern.Atw;
import com.atw.modern.game.Mc;
import com.atw.modern.mixin.IrisPipelineAccess;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.ProjectionType;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.irisshaders.iris.Iris;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.shadows.ShadowRenderer;
import net.irisshaders.iris.targets.RenderTargets;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderBuffers;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.feature.submit.SubmitNode;
import net.minecraft.client.renderer.feature.submit.TranslucentSubmit;
import org.joml.Matrix4f;

/**
 * Names, signs and other words of the world, drawn at the screen's own size after a shader pack has finished its picture, however
 * small the pack's world is. They stand behind and before things as always, by the pack's own depth: that of the solid world, so
 * that words in water stay readable, and that of the hand.
 */
public final class FullSize {
    /** -Datw.words.full=false leaves words to the pack, as Iris does. The test driver changes it while playing. */
    public static boolean wanted = !"false".equals(System.getProperty("atw.words.full"));

    /** Not looked at with OpenGL yet: there only with -Datw.words.full=true. */
    private static final boolean ASKED = "true".equals(System.getProperty("atw.words.full"));

    private static final RenderPipeline DEPTH = RenderPipeline.builder()
            .withLocation(Mc.id("atw", "pipeline/words_depth"))
            .withVertexShader(Mc.id("minecraft", "core/screentriangle"))
            .withFragmentShader(Mc.id("atw", "core/words_depth"))
            .withBindGroupLayout(BindGroupLayouts.SAMPLER0_SAMPLER1_SAMPLER2)
            .withDepthStencilState(new DepthStencilState(CompareOp.ALWAYS_PASS, true))
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .build();

    private static SubmitNodeStorage words;
    private static RenderBuffers buffers;
    private static FeatureRenderDispatcher dispatcher;
    private static GpuTexture depth;
    private static GpuTextureView depthView;
    private static boolean collecting, any, ready, adding, failed;
    /** The small depth that is exchanged while outlines are drawn. */
    private static GpuTextureView outlined;
    private static GpuBufferSlice projection;
    private static ProjectionType projectionType;
    private static final Matrix4f view = new Matrix4f();

    private FullSize() {}

    /** The world begins: from here on words are ours, if a pack draws it. */
    public static void begin(Matrix4f viewRotation) {
        collecting = any = ready = false;
        if (!Packs.IRIS || !wanted || failed || !ASKED && net.irisshaders.iris.pipeline.GraphicsBackend.isOpenGL() || !(Iris.getPipelineManager().getPipelineNullable() instanceof IrisRenderingPipeline)) return;
        try {
            if (words == null) {
                Minecraft mc = Mc.mc();
                words = new SubmitNodeStorage();
                buffers = new RenderBuffers(1);
                dispatcher = new FeatureRenderDispatcher(buffers, mc.getModelManager(), mc.getAtlasManager(), mc.font, mc.gameRenderer.gameRenderState());
            }
            words.setUseImprovedTransparency(false);
            projection = RenderSystem.getProjectionMatrixBuffer();
            projectionType = RenderSystem.getProjectionType();
            view.set(viewRotation);
            collecting = true;
        } catch (Throwable t) {
            fail(t);
        }
    }

    /** Where a word goes instead, or null when it stays where it is. Shadows of names are none of ours. */
    public static SubmitNodeStorage taking() {
        if (!collecting || adding || ShadowRenderer.ACTIVE) return null;
        any = true;
        return words;
    }

    /** A name on its way into one of Minecraft's lists. Whether it goes into ours instead. */
    public static boolean took(int kind, SubmitNode node) {
        SubmitNodeStorage into = taking();
        if (into == null) return false;
        add(() -> {
            if (kind == 1) into.order(0).nameTags.submit(node);
            else into.seeThrough().submit((TranslucentSubmit) node);
        });
        return true;
    }

    /** Hands a word over. What it calls comes back to the same hooks, which then let it through. */
    public static void add(Runnable submit) {
        adding = true;
        try {
            submit.run();
        } finally {
            adding = false;
        }
    }

    /** All words of the world have been handed in. */
    public static void collected() {
        collecting = false;
    }

    /** The pack has finished. Its depth is gone soon, so it is put together now, at the screen's size. */
    public static void finished(IrisRenderingPipeline pipeline) {
        if (!any || failed) return;
        try {
            RenderTargets targets = ((IrisPipelineAccess) pipeline).atw$targets();
            fill(targets.getDepthTextureView(0), targets.getDepthTextureView(1), targets.getDepthTextureView(2));
            ready = true;
        } catch (Throwable t) {
            fail(t);
        }
    }

    private static void fill(GpuTextureView all, GpuTextureView solid, GpuTextureView beforeHand) {
        var window = Mc.mc().getWindow();
        int width = window.getWidth(), height = window.getHeight();
        if (depth == null || depth.getWidth(0) != width || depth.getHeight(0) != height) {
            closeDepth();
            depth = RenderSystem.getDevice().createTexture("ATW words depth", GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING, GpuFormat.D32_FLOAT, width, height, 1, 1);
            depthView = RenderSystem.getDevice().createTextureView(depth);
        }
        GpuSampler nearest = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "ATW words depth", RenderPassLayouts.DEPTH_ONLY, depthView)) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(DEPTH, pass.activeSubpass()));
            pass.setUniform("Sampler0", all, nearest);
            pass.setUniform("Sampler1", solid, nearest);
            pass.setUniform("Sampler2", beforeHand, nearest);
            pass.draw(3, 1, 0, 0);
        }
    }

    /** Lunar draws outlines against the world's depth. Outlines of the screen's size beside a smaller world need that depth at their size. */
    public static void outlines(RenderTarget outlines, RenderTarget world) {
        if (outlines.width == world.width && outlines.height == world.height || world.getDepthTextureView() == null) return;
        GpuTextureView small = world.getDepthTextureView();
        // Without this depth the pass cannot be drawn at all, so an error here is Minecraft's to report.
        fill(small, small, small);
        outlined = small;
    }

    public static void outlinesDone() {
        outlined = null;
    }

    public static GpuTextureView depthFor(GpuTextureView asked) {
        return outlined != null && asked == outlined ? depthView : asked;
    }

    /** The picture has the screen's size again, and nothing of the HUD is in it yet. */
    public static void draw(RenderTarget main) {
        if (!any) return;
        any = false;
        GpuBufferSlice before = RenderSystem.getProjectionMatrixBuffer();
        ProjectionType typeBefore = RenderSystem.getProjectionType();
        var stack = RenderSystem.getModelViewStack();
        stack.pushMatrix();
        try (FeatureRenderDispatcher.PreparedFrame frame = prepare(stack)) {
            if (ready && !frame.isEmpty()) try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "ATW words", RenderPassLayouts.COLOR_DEPTH, main.getColorTextureView(), depthView)) {
                RenderSystem.bindDefaultUniforms(pass);
                FeatureRenderDispatcher.renderAllFeatures(pass, frame);
            }
        } catch (Throwable t) {
            fail(t);
        } finally {
            stack.popMatrix();
            RenderSystem.setProjectionMatrix(before, typeBefore);
            if (buffers != null) buffers.endFrame();
        }
    }

    private static FeatureRenderDispatcher.PreparedFrame prepare(org.joml.Matrix4fStack stack) {
        RenderSystem.setProjectionMatrix(projection, projectionType);
        stack.identity();
        stack.mul(view);
        return dispatcher.prepareFrame(words);
    }

    private static void closeDepth() {
        if (depth == null) return;
        depthView.close();
        depth.close();
        depth = null;
    }

    private static void fail(Throwable t) {
        failed = true;
        collecting = any = false;
        Atw.log("Words of the world are left to the shader pack: " + t);
        t.printStackTrace();
    }
}
