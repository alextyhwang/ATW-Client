package com.atw.modern.game;

import com.atw.modern.Atw;
import com.atw.optimalzone.map.MapProjection;
import com.atw.optimalzone.map.TerrainCache;
//#if MC >= 12105
import net.minecraft.client.Minecraft;
//#elif MC >= 11700
import com.mojang.blaze3d.systems.RenderSystem;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import net.minecraft.client.Minecraft;
//#endif
//#if MC >= 260300
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import net.minecraft.client.renderer.BindGroupLayouts;
//#elif MC >= 260200
import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.renderer.BindGroupLayouts;
//#elif MC >= 12105
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
//#endif
//#if MC >= 260400
import com.mojang.blaze3d.pipeline.RenderPipeline;
//#elif MC >= 260300
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
//#endif

/**
 * The angled map's shader in this Minecraft's own pipeline. The text is one for all versions (modern/shaders); only how it is
 * handed over differs. Where it does not work, ready says so and the map is drawn flat.
 */
public final class Diorama {
    private static final String NAME = "core/diorama";
    private final Sheet numbers;
    private final float[] frame = new float[12];
    private boolean sent;
    /** One answer for both maps, so a computer without support reads about it once. */
    private static Boolean works;

    public Diorama(String map) {
        //#if MC >= 12105
        numbers = new Sheet(map + "_numbers", 16, 1);
        //#else
        numbers = null;
        //#endif
    }

    /** Asks once. The reason why not is in the log. */
    public static boolean ready() {
        if (works == null) {
            try {
                works = prepare();
                if (!works) broken("it did not compile");
            } catch (Throwable error) {
                broken(error);
            }
        }
        return works;
    }

    private static void broken(Object why) {
        works = false;
        Atw.log("The 3D map does not work here, so the map is flat: " + why);
    }

    /** The shape holds places on the ring as texture coordinates, in texels. */
    public void draw(Canvas canvas, Batch shape, TerrainCache cache, MapProjection view, double x, double feet, double z, float partial, double sin, double cos) {
        try {
            send(canvas, shape, cache, view, x, feet, z, partial, sin, cos);
        } catch (RuntimeException | LinkageError error) {
            broken(error);
        }
    }

    private void send(Canvas canvas, Batch shape, TerrainCache cache, MapProjection view, double x, double feet, double z, float partial, double sin, double cos) {
        //#if MC >= 12105
        cache.look(view, x, feet, z, partial, sin, cos, frame);
        boolean same = sent;
        for (int i = 0; i < frame.length; i++) {
            // As diorama.fsh reads it. The turn and the slope are small, so they go enlarged.
            long fixed = Math.round((frame[i] * (i < 2 || i == 3 ? 4096.0 : 1) + 32768) * 65536);
            int number = (int) (fixed & 255) << 24 | (int) (fixed >> 8 & 0xFFFFFF);
            same &= numbers.data()[i] == number;
            numbers.data()[i] = number;
        }
        if (!same) numbers.upload(0, 0, frame.length, 1);
        sent = true;
        canvas.diorama(shape, ((Sheet) cache.surfaceSheet()).id(), ((Sheet) cache.spanSheet()).id(), numbers.id());
        //#elif MC >= 11700
        // A texture for the numbers would be sent in nearly every frame while the graphics card still reads the last one.
        cache.look(view, x, feet, z, partial, sin, cos, frame);
        for (int i = 0; i < 3; i++) program.safeGetUniform("Look" + i).set(frame[4 * i], frame[4 * i + 1], frame[4 * i + 2], frame[4 * i + 3]);
        canvas.diorama(shape, ((Sheet) cache.surfaceSheet()).id(), ((Sheet) cache.spanSheet()).id(), null);
        //#else
        canvas.diorama(shape, SHADER, cache, view, x, feet, z, partial, sin, cos);
        //#endif
    }

    //#if MC < 11700
    private static final com.atw.optimalzone.map.DioramaShader SHADER = new com.atw.optimalzone.map.DioramaShader(Atw::log);

    private static boolean prepare() {
        return SHADER.ready();
    }
    //#elif MC < 12105
    private static String text() throws IOException {
        try (InputStream in = Diorama.class.getResourceAsStream("/assets/atw/shaders/" + NAME + ".fsh")) {
            if (in == null) throw new IOException("The shader is missing");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    //#if MC >= 12102
    static net.minecraft.client.renderer.CompiledShaderProgram program;

    private static boolean prepare() throws Exception {
        if (program != null) return true;
        // Not through the game's list of shaders: one that fails there takes the player's resource packs along.
        String vertex;
        try (InputStream in = Mc.resource(Mc.id("minecraft", "shaders/core/position_tex_color.vsh"))) {
            vertex = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        var vertexShader = com.mojang.blaze3d.shaders.CompiledShader.compile(Mc.id("atw", NAME), com.mojang.blaze3d.shaders.CompiledShader.Type.VERTEX, vertex);
        var fragmentShader = com.mojang.blaze3d.shaders.CompiledShader.compile(Mc.id("atw", NAME), com.mojang.blaze3d.shaders.CompiledShader.Type.FRAGMENT, text());
        var linked = net.minecraft.client.renderer.CompiledShaderProgram.link(vertexShader, fragmentShader, com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_TEX_COLOR);
        java.util.List<Float> one = java.util.List.of(1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f);
        linked.setupUniforms(java.util.List.of(new net.minecraft.client.renderer.ShaderProgramConfig.Uniform("ModelViewMat", "matrix4x4", 16, one),
                new net.minecraft.client.renderer.ShaderProgramConfig.Uniform("ProjMat", "matrix4x4", 16, one),
                new net.minecraft.client.renderer.ShaderProgramConfig.Uniform("Look0", "float", 4, java.util.List.of(0f, 0f, 0f, 0f)),
                new net.minecraft.client.renderer.ShaderProgramConfig.Uniform("Look1", "float", 4, java.util.List.of(0f, 0f, 0f, 0f)),
                new net.minecraft.client.renderer.ShaderProgramConfig.Uniform("Look2", "float", 4, java.util.List.of(0f, 0f, 0f, 0f))),
                java.util.List.of(new net.minecraft.client.renderer.ShaderProgramConfig.Sampler("Sampler0"), new net.minecraft.client.renderer.ShaderProgramConfig.Sampler("Sampler1")));
        program = linked;
        return true;
    }
    //#else
    static net.minecraft.client.renderer.ShaderInstance program;
    private static final String SETUP = "{\"blend\":{\"func\":\"add\",\"srcrgb\":\"srcalpha\",\"dstrgb\":\"1-srcalpha\"},\"vertex\":\"position_tex_color\",\"fragment\":\"atw_diorama\","
            + "\"attributes\":[\"Position\",\"UV0\",\"Color\"],\"samplers\":[{\"name\":\"Sampler0\"},{\"name\":\"Sampler1\"}],\"uniforms\":["
            + "{\"name\":\"ModelViewMat\",\"type\":\"matrix4x4\",\"count\":16,\"values\":[1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1]},"
            + "{\"name\":\"ProjMat\",\"type\":\"matrix4x4\",\"count\":16,\"values\":[1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1]},"
            + "{\"name\":\"Look0\",\"type\":\"float\",\"count\":4,\"values\":[0,0,0,0]},{\"name\":\"Look1\",\"type\":\"float\",\"count\":4,\"values\":[0,0,0,0]},"
            + "{\"name\":\"Look2\",\"type\":\"float\",\"count\":4,\"values\":[0,0,0,0]}]}";

    private static boolean prepare() throws Exception {
        if (program != null) return true;
        // Not through the game's list of shaders: one that fails there ends the loading of all resources.
        String fragment = text();
        net.minecraft.server.packs.resources.ResourceProvider files = name -> {
            String own = name.getPath().endsWith("atw_diorama.json") ? SETUP : name.getPath().endsWith("atw_diorama.fsh") ? fragment : null;
            if (own == null) return Minecraft.getInstance().getResourceManager().getResource(name);
            InputStream in = new java.io.ByteArrayInputStream(own.getBytes(StandardCharsets.UTF_8));
            //#if MC >= 11903
            return java.util.Optional.of(new net.minecraft.server.packs.resources.Resource(Minecraft.getInstance().getResourceManager().getResource(
                    Mc.id("minecraft", "shaders/core/position_tex_color.json")).get().source(), () -> in));
            //#elif MC >= 11900
            return java.util.Optional.of(new net.minecraft.server.packs.resources.Resource("atw", () -> in));
            //#else
            return new net.minecraft.server.packs.resources.SimpleResource("atw", name, in, null);
            //#endif
        };
        program = new net.minecraft.client.renderer.ShaderInstance(files, "atw_diorama", com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_TEX_COLOR);
        return true;
    }
    //#endif
    //#else
    // Not in the game's list of pipelines: one that fails there ends the loading of all resources. It is compiled when asked for.
    static final RenderPipeline PIPELINE = RenderPipeline.builder()
            .withLocation(Mc.id("atw", "pipeline/diorama"))
            .withVertexShader(Mc.id("minecraft", "core/position_tex_color"))
            .withFragmentShader(Mc.id("atw", NAME))
            .withCull(false)
            //#if MC >= 260200
            .withBindGroupLayout(BindGroupLayouts.PROJECTION)
            .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
            .withBindGroupLayout(BindGroupLayouts.SAMPLER0_SAMPLER1_SAMPLER2)
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX_COLOR)
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            //#else
            //#if MC >= 12106
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            //#else
            .withUniform("ModelViewMat", UniformType.MATRIX4X4)
            .withUniform("ProjMat", UniformType.MATRIX4X4)
            //#endif
            .withSampler("Sampler0")
            .withSampler("Sampler1")
            .withSampler("Sampler2")
            //#if MC >= 260100
            .withColorTargetState(new com.mojang.blaze3d.pipeline.ColorTargetState(BlendFunction.TRANSLUCENT))
            //#else
            .withBlend(BlendFunction.TRANSLUCENT)
            //#endif
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.QUADS)
            //#endif
            .build();

    private static boolean prepare() {
        //#if MC >= 260400
        return RenderSystem.getCompiledPipelineNullable(PIPELINE, net.minecraft.client.renderer.RenderPassLayouts.COLOR_ONLY.subpass(0)) != null;
        //#elif MC >= 260300
        return RenderSystem.getCompiledPipelineNullable(PIPELINE) != null;
        //#else
        return RenderSystem.getDevice().precompilePipeline(PIPELINE).isValid();
        //#endif
    }

    //#if MC < 12106
    private static final Object[] TEXTURES = new Object[3];
    private static net.minecraft.client.renderer.RenderType layer;

    /** The shader as a layer of the interface, with these textures from now on. */
    static net.minecraft.client.renderer.RenderType layer(Object columns, Object spans, Object numbers) {
        TEXTURES[0] = columns;
        TEXTURES[1] = spans;
        TEXTURES[2] = numbers;
        if (layer == null) {
            try {
                layer = makeLayer();
            } catch (ReflectiveOperationException changed) {
                throw new IllegalStateException(changed);
            }
        }
        return layer;
    }

    private static void bind() {
        for (int i = 0; i < 3; i++) RenderSystem.setShaderTexture(i, Minecraft.getInstance().getTextureManager().getTexture((net.minecraft.resources.ResourceLocation) TEXTURES[i]).getTexture());
    }

    /** The game keeps the parts of its layers to itself, so they are found by their types. */
    private static net.minecraft.client.renderer.RenderType makeLayer() throws ReflectiveOperationException {
        Object builder = null, state = null;
        for (var make : net.minecraft.client.renderer.RenderType.class.getDeclaredMethods()) {
            var takes = make.getParameterTypes();
            if (takes.length != 4 || takes[0] != String.class || takes[2] != RenderPipeline.class) continue;
            for (var first : takes[3].getDeclaredMethods()) if (java.lang.reflect.Modifier.isStatic(first.getModifiers()) && first.getParameterCount() == 0) {
                first.setAccessible(true);
                builder = first.invoke(null);
            }
            for (var set : builder.getClass().getDeclaredMethods()) {
                if (set.getParameterCount() != 1) continue;
                // The textures are the one part made from two Runnables alone.
                for (var part : set.getParameterTypes()[0].getDeclaredConstructors()) if (java.util.Arrays.equals(part.getParameterTypes(), new Class<?>[]{Runnable.class, Runnable.class})
                        && holdsTextures(set.getParameterTypes()[0])) {
                    part.setAccessible(true);
                    set.setAccessible(true);
                    set.invoke(builder, part.newInstance((Runnable) Diorama::bind, (Runnable) () -> {}));
                }
            }
            for (var end : builder.getClass().getDeclaredMethods()) if (end.getReturnType() == takes[3] && java.util.Arrays.equals(end.getParameterTypes(), new Class<?>[]{boolean.class})) {
                end.setAccessible(true);
                state = end.invoke(builder, false);
            }
            make.setAccessible(true);
            return (net.minecraft.client.renderer.RenderType) make.invoke(null, "atw_map", 1536, PIPELINE, state);
        }
        throw new NoSuchMethodException("RenderType.create");
    }

    /** Of all parts only the textures can name one that is cut out. */
    private static boolean holdsTextures(Class<?> part) {
        for (var method : part.getDeclaredMethods()) if (method.getReturnType() == java.util.Optional.class && method.getParameterCount() == 0) return true;
        return false;
    }
    //#endif

    //#if MC >= 260400
    static final net.minecraft.client.gui.GuiPipeline SHAPE = net.minecraft.client.gui.GuiPipeline.of(() -> PIPELINE);
    //#endif
    //#endif
}
