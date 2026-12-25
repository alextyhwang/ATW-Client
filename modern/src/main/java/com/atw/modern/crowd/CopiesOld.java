//#only MC == 12111
package com.atw.modern.crowd;

import com.atw.fast.crowd.CopyShader;
import com.atw.fast.crowd.Runs;
import com.atw.fast.crowd.Shelf;
import com.atw.modern.Atw;
import com.atw.modern.shaders.Packs;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.shaders.ShaderType;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.SheetedDecalTextureGenerator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.item.ItemStackRenderState.FoilType;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;
import org.joml.Matrix4fc;

/**
 * What {@code Copies} is in 26.4.1, for 1.21.11: here the game draws at once, a texture at a time, so our copies follow inside {@code RenderType.draw}. Pipelines know no data
 * per copy yet; the places come from a uniform block ({@link Runs#blocks}).
 */
public final class CopiesOld {
    /** The switch. Can change at any time. */
    public static boolean on = !"0".equals(System.getenv("ATW_COPIES"));

    private static final class Ride {
        final ArrayList<Runs.Run> runs = new ArrayList<>();
        GpuBuffer records;
    }

    private static final class Way { RenderPipeline copies; boolean good; }

    /** On the game's outlines: the color it was told last. */
    public interface Colored { int atw$color(); }
    /** On a picture in an atlas. */
    public interface Picture { NativeImage atw$picture(); }

    private static final int RING = 4;
    private static final int[] NONE = {};
    private static final String OUTLINE = "outline", BLOCK = "AtwCopies", SHADER = "copies/";
    private static final Shelf<RenderType, VertexFormat> SHELF = new Shelf<>();
    private static final Map<RenderPipeline, Way> WAYS = new IdentityHashMap<>();
    private static final Map<SpriteContents, Boolean> CLEAR = new java.util.WeakHashMap<>();
    private static final Runs RUNS = new Runs();
    /** What waits for the game to draw this texture. The last one can still take copies as long as it has no buffer. */
    private static final Map<RenderType, ArrayList<Ride>> WAITING = new HashMap<>();
    private static final List<ArrayList<GpuBuffer>> FREE = new ArrayList<>();
    static { for (int i = 0; i < RING; i++) FREE.add(new ArrayList<>()); }
    private static final PoseStack.Pose STRAIGHT = new PoseStack().last(), POINT;
    static { PoseStack none = new PoseStack(); none.last().pose().scale(0); POINT = none.last(); }

    private static final boolean LOG = Boolean.getBoolean("atw.copies.log");
    private static final java.util.TreeMap<String, Integer> WHY = new java.util.TreeMap<>();
    private static boolean why(String reason) { if (LOG) WHY.merge(reason, 1, Integer::sum); return false; }

    private static boolean broken, reported, pack = true;
    private static int frame, taken;

    private CopiesOld() {}

    /** In place of the game's own call that writes a thing's corners. */
    public static void item(ItemDisplayContext where, PoseStack pose, MultiBufferSource buffers, int light, int overlay, int[] tints, List<BakedQuad> quads, RenderType type, FoilType foil) {
        if (!take(where, pose.last().pose(), buffers, light, overlay, tints, quads, type, foil)) ItemRenderer.renderItem(where, pose, buffers, light, overlay, tints, quads, type, foil);
    }

    private static boolean take(ItemDisplayContext where, Matrix4fc m, MultiBufferSource buffers, int light, int overlay, int[] tints, List<BakedQuad> quads, RenderType type, FoilType foil) {
        if (!on || broken || pack) return LOG && on && why(broken ? "broken" : "a shader pack");
        if (where == ItemDisplayContext.GUI || where.firstPerson() || quads.isEmpty()) return why("in " + where);
        try {
            boolean outline = buffers instanceof Colored;
            RenderType own = outline ? type.outline().orElse(null) : type;
            if (own == null) return false;
            Shelf.Look look = SHELF.lookInto(quads, outline ? OUTLINE : foil == FoilType.NONE ? type : List.of(foil, type), outline ? NONE : tints);
            if (look.never) return why("cannot be kept: " + quads.get(0).sprite().contents().name());
            if (look.models == null) {
                if (!look.wanted()) return why("new");
                build(look, quads, tints, own, foil, outline);
                if (look.never) return false;
            }
            for (int model : look.models) if (!way(SHELF.model(model).type)) return why("no way yet for " + SHELF.model(model).type.pipeline().getLocation());
            int color = outline ? ((Colored) buffers).atw$color() : -1;
            for (int number : look.models) {
                RenderType drawn = SHELF.model(number).type;
                ArrayList<Ride> rides = WAITING.computeIfAbsent(drawn, none -> new ArrayList<>(2));
                Ride ride = rides.isEmpty() ? null : rides.get(rides.size() - 1);
                if (ride == null || ride.records != null) {
                    rides.add(ride = new Ride());
                    // The game draws what has corners: one shape without area.
                    (outline ? buffers.getBuffer(type) : buffers.getBuffer(drawn)).putBulkData(POINT, quads.get(0), 1, 1, 1, 1, light, overlay);
                }
                Runs.Run run = RUNS.of(ride.runs, number);
                int at = run.add(light, overlay, rgba(color));
                run.row(at, m.m00(), m.m10(), m.m20(), m.m30());
                run.row(at + 4, m.m01(), m.m11(), m.m21(), m.m31());
                run.row(at + 8, m.m02(), m.m12(), m.m22(), m.m32());
            }
            if (LOG) why("rides along");
            return true;
        } catch (RuntimeException | LinkageError error) { stop(error); return false; }
    }

    private static int rgba(int argb) { return argb & 0xFF00FF00 | argb >> 16 & 255 | (argb & 255) << 16; }

    /** Lets the game write the corners once, standing straight, without light: the thing, and once more for what shines on it. */
    private static void build(Shelf.Look look, List<BakedQuad> quads, int[] tints, RenderType own, FoilType foil, boolean outline) {
        look.never = true;
        for (BakedQuad quad : quads) {
            // Moving pictures only move while somebody says that they are seen. Whatever is half see-through has to be sorted; all others only say so.
            if (quad.sprite().contents().isAnimated() || own.sortOnUpload() && !clear(quad.sprite().contents())) return;
        }
        List<RenderType> types = outline ? List.of(own) : ItemRenderer.getFoilRenderTypes(own, true, foil != FoilType.NONE);
        int[] models = new int[types.size()];
        for (int i = 0; i < models.length; i++) {
            RenderType type = types.get(i);
            if (type.mode() != VertexFormat.Mode.QUADS) return;
            float[] box = {9e9F, 9e9F, 9e9F, -9e9F, -9e9F, -9e9F};
            try (ByteBufferBuilder room = new ByteBufferBuilder(1 << 14)) {
                BufferBuilder corners = new BufferBuilder(room, VertexFormat.Mode.QUADS, type.format());
                VertexConsumer out = i > 0 && foil == FoilType.SPECIAL ? new SheetedDecalTextureGenerator(corners, STRAIGHT, 0.0078125F) : corners;
                for (BakedQuad quad : quads) {
                    int tint = outline || !quad.isTinted() || quad.tintIndex() < 0 || quad.tintIndex() >= tints.length ? -1 : tints[quad.tintIndex()];
                    out.putBulkData(STRAIGHT, quad, (tint >> 16 & 255) / 255F, (tint >> 8 & 255) / 255F, (tint & 255) / 255F, (tint >>> 24) / 255F, 0, OverlayTexture.NO_OVERLAY);
                }
                try (MeshData mesh = corners.buildOrThrow()) {
                    if (mesh.drawState().format() != type.format()) return;
                    models[i] = SHELF.put(type, type.format(), type.format().getVertexSize(), mesh.vertexBuffer(), box);
                    if (models[i] < 0) return;
                }
            }
        }
        look.models = models;
        look.never = false;
    }

    /** Whether a picture's points are each there or not there. */
    private static boolean clear(SpriteContents of) {
        return CLEAR.computeIfAbsent(of, contents -> {
            NativeImage picture = ((Picture) contents).atw$picture();
            for (int y = 0; y < contents.height(); y++) for (int x = 0; x < contents.width(); x++) {
                int alpha = picture.getPixel(x, y) >>> 24;
                if (alpha > 0 && alpha < 255) return false;
            }
            return true;
        });
    }

    private static boolean way(RenderType type) {
        RenderPipeline own = type.pipeline();
        Way way = WAYS.get(own);
        if (way == null) {
            WAYS.put(own, way = new Way());
            way.copies = copies(own);
            way.good = way.copies != null && RenderSystem.getDevice().precompilePipeline(way.copies).isValid();
            if (!way.good) Atw.log("Copies: " + own.getLocation() + " stays with the game");
        }
        return way.good;
    }

    /** The game's pipeline with our vertex shader. Its other settings go along by the way the game itself builds on a pipeline. */
    private static RenderPipeline copies(RenderPipeline of) {
        RenderPipeline.Builder b = RenderPipeline.builder().withLocation(Identifier.fromNamespaceAndPath("atw", SHADER + of.getLocation().getNamespace() + "/" + of.getLocation().getPath()));
        b.withVertexShader(Identifier.fromNamespaceAndPath("atw", SHADER + of.getVertexShader().getNamespace() + "/" + of.getVertexShader().getPath())).withFragmentShader(of.getFragmentShader());
        for (Map.Entry<String, String> value : of.getShaderDefines().values().entrySet()) {
            String v = value.getValue();
            if (v.matches("-?\\d+")) b.withShaderDefine(value.getKey(), Integer.parseInt(v));
            else if (v.matches("-?[\\d.]+(E-?\\d+)?")) b.withShaderDefine(value.getKey(), Float.parseFloat(v));
            else return null;
        }
        for (String flag : of.getShaderDefines().flags()) b.withShaderDefine(flag);
        for (String sampler : of.getSamplers()) b.withSampler(sampler);
        for (RenderPipeline.UniformDescription uniform : of.getUniforms())
            if (uniform.textureFormat() == null) b.withUniform(uniform.name(), uniform.type()); else b.withUniform(uniform.name(), uniform.type(), uniform.textureFormat());
        if (of.getBlendFunction().isPresent()) b.withBlend(of.getBlendFunction().get()); else b.withoutBlend();
        return b.withUniform(BLOCK, UniformType.UNIFORM_BUFFER).withDepthTestFunction(of.getDepthTestFunction()).withPolygonMode(of.getPolygonMode()).withCull(of.isCull())
                .withColorWrite(of.isWriteColor(), of.isWriteAlpha()).withDepthWrite(of.isWriteDepth()).withColorLogic(of.getColorLogic())
                .withDepthBias(of.getDepthBiasScaleFactor(), of.getDepthBiasConstant()).withVertexFormat(of.getVertexFormat(), of.getVertexFormatMode()).build();
    }

    /** The source of one of our vertex shaders, made from the game's (or a resource pack's), or null when the name is not ours. */
    public static String shader(Identifier id, ShaderType type, Function<Identifier, String> game) {
        if (type != ShaderType.VERTEX || !id.getNamespace().equals("atw") || !id.getPath().startsWith(SHADER)) return null;
        String path = id.getPath().substring(SHADER.length()), own = game.apply(Identifier.fromNamespaceAndPath(path.substring(0, path.indexOf('/')), path.substring(path.indexOf('/') + 1)));
        return own == null ? null : CopyShader.blocks(own);
    }

    // ---- Around the game's draws ----

    /** Before the game begins to draw this texture: nothing can be sent while it does. */
    public static void send(RenderType type) {
        ArrayList<Ride> rides = WAITING.get(type);
        if (broken || rides == null || rides.isEmpty() || rides.get(rides.size() - 1).records != null) return;
        try {
            for (Shelf.Store<VertexFormat> store : SHELF.stores()) if (store.waiting()) {
                if (store.buffer == null || ((GpuBuffer) store.buffer).size() < store.end()) {
                    if (store.buffer != null) ((GpuBuffer) store.buffer).close();
                    store.buffer = RenderSystem.getDevice().createBuffer(() -> "ATW copies, corners", GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_COPY_DST, store.room());
                    store.again();
                }
                int from = store.sent();
                ByteBuffer more = store.fresh();
                RenderSystem.getDevice().createCommandEncoder().writeToBuffer(((GpuBuffer) store.buffer).slice(from, more.remaining()), more);
            }
            boolean[] colored = new boolean[SHELF.models()];
            for (int i = 0; i < colored.length; i++) colored[i] = SHELF.model(i).type.isOutline();
            ByteBuffer records = RUNS.blocks(Math.max(64, RenderSystem.getDevice().getUniformOffsetAlignment()), colored);
            // A shader sees a whole block, also behind the last copy.
            GpuBuffer to = buffer(records.remaining() + Runs.BLOCK * 64);
            RenderSystem.getDevice().createCommandEncoder().writeToBuffer(to.slice(0, records.remaining()), records);
            for (ArrayList<Ride> all : WAITING.values()) for (Ride ride : all) if (ride.records == null) ride.records = to;
            RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS).getBuffer(SHELF.longest() / 4 * 6);
        } catch (RuntimeException | LinkageError error) { stop(error); }
    }

    private static GpuBuffer buffer(int size) {
        ArrayList<GpuBuffer> mine = FREE.get(frame % RING);
        while (taken < mine.size()) {
            GpuBuffer old = mine.get(taken);
            if (old.size() >= size) { taken++; return old; }
            old.close();
            mine.remove(taken);
        }
        GpuBuffer made = RenderSystem.getDevice().createBuffer(() -> "ATW copies, places", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, Math.max(1 << 14, size * 2));
        mine.add(made);
        taken++;
        return made;
    }

    /** Right after the game's own draw, everything is still bound. */
    public static void draw(RenderType type, RenderPass pass) {
        ArrayList<Ride> rides = broken ? null : WAITING.get(type);
        if (LOG) why("drawn: " + type.pipeline().getLocation());
        if (rides == null || rides.isEmpty()) return;
        try {
            pass.setPipeline(WAYS.get(type.pipeline()).copies);
            RenderSystem.AutoStorageIndexBuffer order = RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS);
            pass.setIndexBuffer(order.getBuffer(SHELF.longest() / 4 * 6), order.type());
            for (Ride ride : rides) {
                if (ride.records == null) continue;
                for (Runs.Run run : ride.runs) {
                    Shelf.Model<RenderType, VertexFormat> model = SHELF.model(run.model);
                    pass.setVertexBuffer(0, (GpuBuffer) model.store.buffer);
                    for (int from = 0; from < run.count(); from += Runs.BLOCK) {
                        pass.setUniform(BLOCK, ride.records.slice(run.first() + from * 64L, Runs.BLOCK * 64L));
                        pass.drawIndexed(model.first, 0, model.corners / 4 * 6, Math.min(Runs.BLOCK, run.count() - from));
                    }
                }
            }
            rides.clear();
            if (!reported) { reported = true; Atw.log("Copies: things in hands ride along"); }
        } catch (RuntimeException | LinkageError error) { stop(error); }
    }

    /** Before the world of a new frame. */
    public static void frame() {
        frame++;
        if (LOG && frame % 300 == 0) {
            StringBuilder all = new StringBuilder("Copies, " + SHELF.models() + " models, " + WAYS.size() + " ways");
            WHY.forEach((reason, times) -> all.append(String.format(java.util.Locale.ROOT, "\n  %7.2f  %s", times / 300.0, reason)));
            WHY.clear();
            Atw.log(all.toString());
        }
        taken = 0;
        RUNS.clear();
        for (ArrayList<Ride> rides : WAITING.values()) rides.clear();
        pack = Packs.IRIS && Shaded.pack();
        if (!SHELF.stale()) return;
        for (Shelf.Store<VertexFormat> store : SHELF.stores()) if (store.buffer != null) ((GpuBuffer) store.buffer).close();
        SHELF.clear();
        WAITING.clear();
    }

    /** Apart, so that Iris is only touched where it is. */
    private static final class Shaded {
        static boolean pack() { return net.irisshaders.iris.Iris.getPipelineManager().getPipelineNullable() instanceof net.irisshaders.iris.pipeline.IrisRenderingPipeline; }
    }

    private static void stop(Throwable error) {
        broken = true;
        Atw.log("Copies are off, the game draws all things: " + error);
    }
}
