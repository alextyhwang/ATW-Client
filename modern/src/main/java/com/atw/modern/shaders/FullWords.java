//#only MC == 12111
package com.atw.modern.shaders;

import com.atw.modern.Atw;
import com.atw.modern.game.Mc;
import com.atw.modern.mixin.IrisDepthAccess;
import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.lang.reflect.Method;
import java.util.List;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import net.irisshaders.iris.Iris;
import net.irisshaders.iris.shadows.ShadowRenderer;
import net.irisshaders.iris.targets.RenderTargets;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import org.joml.Matrix4f;

/**
 * Names and signs after a shader pack has finished its picture, clear and white instead of faint: what FullSize does on 26.4.1, with
 * the drawing calls of 1.21.11. They stand behind things by the pack's depth of the solid world and by the hand.
 */
public final class FullWords {
    private static final boolean WANTED = !"false".equals(System.getProperty("atw.words.full"));

    private static final RenderPipeline DEPTH = RenderPipeline.builder()
            .withLocation(Mc.id("atw", "pipeline/words_depth"))
            .withVertexShader("core/screenquad")
            .withFragmentShader(Mc.id("atw", "core/words_depth"))
            .withSampler("Sampler0").withSampler("Sampler1").withSampler("Sampler2")
            .withColorWrite(false, false)
            .withDepthWrite(true)
            // Always true against a depth just cleared. Without any test nothing would be written.
            .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
            .withVertexFormat(DefaultVertexFormat.EMPTY, VertexFormat.Mode.TRIANGLES)
            .build();

    private static SubmitNodeStorage words;
    private static MultiBufferSource.BufferSource buffer;
    private static FeatureRenderDispatcher dispatcher;
    private static GpuTexture depth;
    private static GpuTextureView depthView;
    private static boolean collecting, any, adding, failed, looked;
    /** Lunar's own list of names beside Minecraft's. */
    private static Method lunarNames;
    private static GpuBufferSlice projection;
    private static ProjectionType projectionType;
    private static final Matrix4f view = new Matrix4f();

    private FullWords() {}

    public static void begin() {
        collecting = any = false;
        if (!Packs.IRIS || !WANTED || failed || Iris.getCurrentPack().isEmpty()) return;
        try {
            if (words == null) {
                Minecraft mc = Mc.mc();
                words = new SubmitNodeStorage();
                buffer = MultiBufferSource.immediate(new ByteBufferBuilder(1 << 16));
                dispatcher = new FeatureRenderDispatcher(words, mc.getBlockRenderer(), buffer, mc.getAtlasManager(), mc.renderBuffers().outlineBufferSource(), mc.renderBuffers().crumblingBufferSource(), mc.font);
            }
            projection = RenderSystem.getProjectionMatrixBuffer();
            projectionType = RenderSystem.getProjectionType();
            view.set(RenderSystem.getModelViewStack());
            collecting = true;
        } catch (Throwable t) {
            fail(t);
        }
    }

    public static SubmitNodeStorage taking() {
        if (!collecting || adding || ShadowRenderer.ACTIVE) return null;
        any = true;
        return words;
    }

    public static void add(Runnable submit) {
        adding = true;
        try {
            submit.run();
        } finally {
            adding = false;
        }
    }

    /** All words have been handed in. Lunar's names wait in a list of their own beside Minecraft's and move over now. */
    public static void collected(SubmitNodeStorage from) {
        if (!collecting) return;
        collecting = false;
        try {
            if (!looked) {
                looked = true;
                for (Method method : from.order(0).getClass().getMethods()) if (method.getName().equals("lunar$getNametags") && List.class.isAssignableFrom(method.getReturnType())) lunarNames = method;
            }
            if (lunarNames == null) return;
            @SuppressWarnings("unchecked")
            List<Object> theirs = (List<Object>) lunarNames.invoke(from.order(0)), ours = (List<Object>) lunarNames.invoke(words.order(0));
            if (theirs.isEmpty()) return;
            ours.addAll(theirs);
            theirs.clear();
            any = true;
        } catch (Throwable t) {
            fail(t);
        }
    }

    /** The pack's picture is in the game's own target, and so is its depth. */
    public static void finished(Object pipeline) {
        if (!any || failed) return;
        any = false;
        GpuBufferSlice before = RenderSystem.getProjectionMatrixBuffer();
        ProjectionType typeBefore = RenderSystem.getProjectionType();
        var stack = RenderSystem.getModelViewStack();
        stack.pushMatrix();
        try {
            RenderTarget main = Mc.mc().getMainRenderTarget();
            RenderTargets targets = ((IrisDepthAccess) pipeline).atw$targets();
            depth(main, targets);
            RenderSystem.setProjectionMatrix(projection, projectionType);
            stack.identity();
            stack.mul(view);
            dispatcher.renderAllFeatures();
            buffer.endBatch();
        } catch (Throwable t) {
            fail(t);
        } finally {
            stack.popMatrix();
            RenderSystem.setProjectionMatrix(before, typeBefore);
        }
    }

    private static void depth(RenderTarget main, RenderTargets targets) {
        var device = RenderSystem.getDevice();
        if (depth == null || depth.getWidth(0) != main.width || depth.getHeight(0) != main.height) {
            if (depth != null) {
                depthView.close();
                depth.close();
            }
            depth = device.createTexture("ATW words depth", GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_COPY_SRC, main.getDepthTexture().getFormat(), main.width, main.height, 1, 1);
            depthView = device.createTextureView(depth);
        }
        var nearest = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        try (GpuTextureView all = device.createTextureView(targets.getDepthTexture()); GpuTextureView solid = device.createTextureView(targets.getDepthTextureNoTranslucents()); GpuTextureView beforeHand = device.createTextureView(targets.getDepthTextureNoHand());
                RenderPass pass = device.createCommandEncoder().createRenderPass(() -> "ATW words depth", main.getColorTextureView(), OptionalInt.empty(), depthView, OptionalDouble.of(1))) {
            pass.setPipeline(DEPTH);
            pass.bindTexture("Sampler0", all, nearest);
            pass.bindTexture("Sampler1", solid, nearest);
            pass.bindTexture("Sampler2", beforeHand, nearest);
            pass.draw(0, 3);
        }
        // Words are drawn against the game's own depth. Nobody needs that one any more: the hand and the HUD clear it.
        device.createCommandEncoder().copyTextureToTexture(depth, main.getDepthTexture(), 0, 0, 0, 0, 0, main.width, main.height);
    }

    private static void fail(Throwable t) {
        failed = true;
        collecting = any = false;
        Atw.log("Words of the world are left to the shader pack: " + t);
        t.printStackTrace();
    }
}
