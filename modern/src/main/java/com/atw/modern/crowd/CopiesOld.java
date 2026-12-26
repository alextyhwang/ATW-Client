//#only MC == 12111
package com.atw.modern.crowd;

import com.atw.fast.crowd.Bones;
import com.atw.fast.crowd.CopyShader;
import com.atw.fast.crowd.Net;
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
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.object.armorstand.ArmorStandModel;
import net.minecraft.client.model.player.PlayerModel;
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
    /** The switch. Can change at any time. By itself not on a Mac, where it was not measured on this version; ATW_COPIES=1 or 0 says otherwise. */
    public static boolean on = com.atw.modern.Atw.MAC ? "1".equals(System.getenv("ATW_COPIES")) : !"0".equals(System.getenv("ATW_COPIES"));

    /** The same for bodies alone. */
    public static boolean bodies = "1".equals(System.getenv("ATW_COPIES_BODIES"));

    private static final class Ride {
        final ArrayList<Runs.Run> runs = new ArrayList<>();
        final ArrayList<Bones.Run> bodies = new ArrayList<>();
        GpuBuffer records, places;
        boolean sent;
        /** Where this ride's blocks begin among the frame's. */
        int from;
        /** Faces without area the game has from us. When it has no others, its draw becomes ours. */
        int empty;
    }

    private static final int THING = 0, BODY = 1;

    /** Our two ways of drawing with one of the game's pipelines: things, and bodies. */
    private static final class Way { final RenderPipeline[] ours = new RenderPipeline[2]; final boolean[] asked = new boolean[2], good = new boolean[2]; }

    /** On the game's outlines: the color it was told last. */
    public interface Colored { int atw$color(); }
    /** On what writes one outline: whom it writes to, in which color. */
    public interface Outlined { VertexConsumer atw$to(); int atw$argb(); }
    /** On whoever writes corners: the type they are for, as long as they come from the game's own buffers. */
    public interface Typed { RenderType atw$type(); void atw$type(RenderType type); }
    /** For the texture of a type's main picture, or null. */
    public interface Pictured { Object atw$main(); }
    /** On a picture in an atlas. */
    public interface Picture { NativeImage atw$picture(); }

    private static final int RING = 4;
    private static final int[] NONE = {};
    private static final String OUTLINE = "outline", BLOCK = "AtwCopies";
    private static final String[] SHADERS = {"copies/", "bodies/"};
    private static final Shelf<RenderType, VertexFormat> SHELF = new Shelf<>();
    private static final Map<RenderPipeline, Way> WAYS = new IdentityHashMap<>();
    private static final Map<SpriteContents, Boolean> CLEAR = new java.util.WeakHashMap<>();
    private static final Runs RUNS = new Runs();
    private static final Bones BONES = new Bones();
    private static final Map<ModelPart, Body> BODIES = new IdentityHashMap<>();
    /** What waits for the game to draw this texture. The last one can still take copies as long as it has no buffer. */
    private static final Map<RenderType, ArrayList<Ride>> WAITING = new HashMap<>();
    private static final List<ArrayList<GpuBuffer>> FREE = new ArrayList<>();
    static { for (int i = 0; i < RING; i++) FREE.add(new ArrayList<>()); }
    private static final PoseStack.Pose STRAIGHT = new PoseStack().last(), POINT;
    static { PoseStack none = new PoseStack(); none.last().pose().scale(0); POINT = none.last(); }

    private static final boolean LOG = Boolean.getBoolean("atw.copies.log");
    private static final java.util.TreeMap<String, Integer> WHY = new java.util.TreeMap<>();
    private static boolean why(String reason) { if (LOG) WHY.merge(reason, 1, Integer::sum); return false; }

    private static boolean reported, pack = true, closed;
    private static final Net NET = new Net(error -> Atw.log("Copies are off, the game draws all things: " + error));
    private static int frame, taken;
    /** Between the beginning and the end of the world: only then somebody clears up after us. */
    private static boolean world;

    private CopiesOld() {}

    /** In place of the game's own call that writes a thing's corners. */
    public static void item(ItemDisplayContext where, PoseStack pose, MultiBufferSource buffers, int light, int overlay, int[] tints, List<BakedQuad> quads, RenderType type, FoilType foil) {
        if (!take(where, pose.last().pose(), buffers, light, overlay, tints, quads, type, foil)) ItemRenderer.renderItem(where, pose, buffers, light, overlay, tints, quads, type, foil);
    }

    private static boolean take(ItemDisplayContext where, Matrix4fc m, MultiBufferSource buffers, int light, int overlay, int[] tints, List<BakedQuad> quads, RenderType type, FoilType foil) {
        if (!on || NET.broken() || pack) return LOG && on && why(NET.broken() ? "broken" : "a shader pack");
        if (where == ItemDisplayContext.GUI || where.firstPerson() || quads.isEmpty()) return why("in " + where);
        if (!games(buffers)) return why("somebody else's buffer: " + buffers.getClass().getName());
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
            for (int model : look.models) if (!way(SHELF.model(model).type, THING)) return why("no way yet for " + SHELF.model(model).type.pipeline().getLocation());
            int color = outline ? ((Colored) buffers).atw$color() : -1;
            for (int number : look.models) {
                RenderType drawn = SHELF.model(number).type;
                Ride ride = ride(drawn);
                if (ride.empty == 0) {
                    // The game draws what has corners: one shape without area.
                    (outline ? buffers.getBuffer(type) : buffers.getBuffer(drawn)).putBulkData(POINT, quads.get(0), 1, 1, 1, 1, light, overlay);
                    ride.empty++;
                }
                Runs.Run run = RUNS.of(ride.runs, number);
                int at = run.add(light, overlay, rgba(color));
                run.row(at, m.m00(), m.m10(), m.m20(), m.m30());
                run.row(at + 4, m.m01(), m.m11(), m.m21(), m.m31());
                run.row(at + 8, m.m02(), m.m12(), m.m22(), m.m32());
            }
            if (LOG) why("rides along");
            return true;
        } catch (RuntimeException | LinkageError error) { NET.stop(error); return false; }
    }

    /** Whether this is drawn in this frame and by the game. Lunar records what stands still once, in a buffer of its own, and plays that back: a copy would be missing in it for good. */
    private static boolean games(MultiBufferSource buffers) {
        net.minecraft.client.renderer.RenderBuffers all = net.minecraft.client.Minecraft.getInstance().renderBuffers();
        return buffers == all.bufferSource() || buffers == all.outlineBufferSource();
    }

    /** What rides along when the game draws this type next. */
    private static Ride ride(RenderType drawn) {
        ArrayList<Ride> rides = WAITING.computeIfAbsent(drawn, none -> new ArrayList<>(2));
        Ride ride = rides.isEmpty() ? null : rides.get(rides.size() - 1);
        if (ride == null || ride.sent) rides.add(ride = new Ride());
        return ride;
    }

    // ---- Bodies ----

    /** The game wants the corners of this model, everybody has turned and hidden its parts. True when it rides along. */
    public static boolean take(Model<?> model, PoseStack pose, VertexConsumer out, int light, int overlay, int color) {
        if (!on || !bodies || NET.broken() || pack || !world) return false;
        boolean outline = out instanceof Outlined;
        VertexConsumer to = outline ? ((Outlined) out).atw$to() : out;
        // Somebody who writes elsewhere, or changes the corners on their way, is none of ours.
        RenderType type = to instanceof Typed ? ((Typed) to).atw$type() : null;
        if (type == null || type.isOutline() != outline) return false;
        if (model.getClass() != PlayerModel.class && !(model instanceof ArmorStandModel)) return why("no body we know: " + model.getClass().getSimpleName());
        try {
            if (type.mode() != VertexFormat.Mode.QUADS) return false;
            if (!outline && type.sortOnUpload()) {
                if (color >>> 24 != 255) return why("a body to look through");
                if (!Skins.clear(((Pictured) (Object) type).atw$main())) return why("a skin to look through, or nobody knows");
            }
            if (Emissive.shines(to)) return why("a skin that shines");
            Body body = BODIES.get(model.root());
            if (body == null) {
                if (BODIES.containsKey(model.root())) return why("a model built in another way");
                BODIES.put(model.root(), body = Body.of(model.root()));
                if (body == null) return false;
            }
            if (!body.same()) { BODIES.put(model.root(), null); return why("a model somebody changes"); }
            Shelf.Look look = SHELF.look(model.root(), type.format(), NONE);
            if (look.never) return false;
            if (look.models == null && !build(body, type, look)) return false;
            if (!way(type, BODY)) return why("no way yet for " + type.pipeline().getLocation());
            // Nobody sees any part of it: the game would write nothing either.
            if (!body.stand(pose.last().pose())) return true;
            Ride ride = ride(type);
            if (ride.empty == 0) {
                for (int i = 0; i < 4; i++) out.addVertex(0, 0, 0, -1, 0, 0, overlay, light, 0, 1, 0);
                ride.empty++;
            }
            BONES.of(ride.bodies, look.models[0], body.parts()).add(body.m, body.seen, light, overlay, outline ? ((Outlined) out).atw$argb() : color);
            if (LOG) why("bodies ride along");
            return true;
        } catch (RuntimeException | LinkageError error) { NET.stop(error); return false; }
    }

    private static boolean build(Body body, RenderType type, Shelf.Look look) {
        look.never = true;
        try (ByteBufferBuilder room = new ByteBufferBuilder(1 << 14)) {
            BufferBuilder out = new BufferBuilder(room, VertexFormat.Mode.QUADS, type.format());
            body.corners(out);
            try (MeshData mesh = out.buildOrThrow()) {
                if (mesh.drawState().format() != type.format()) return false;
                int number = SHELF.put(null, type.format(), type.format().getVertexSize(), mesh.vertexBuffer(), null);
                if (number < 0) return false;
                look.models = new int[]{number};
            }
        }
        look.never = false;
        return true;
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

    private static boolean way(RenderType type, int kind) {
        RenderPipeline own = type.pipeline();
        Way way = WAYS.get(own);
        if (way == null) WAYS.put(own, way = new Way());
        if (!way.asked[kind]) {
            way.asked[kind] = true;
            way.ours[kind] = copies(own, kind);
            way.good[kind] = way.ours[kind] != null && RenderSystem.getDevice().precompilePipeline(way.ours[kind]).isValid();
            if (!way.good[kind]) Atw.log("Copies: " + own.getLocation() + " stays with the game" + (kind == BODY ? " for bodies" : ""));
        }
        return way.good[kind];
    }

    /** The game's pipeline with our vertex shader. Its other settings go along by the way the game itself builds on a pipeline. */
    private static RenderPipeline copies(RenderPipeline of, int kind) {
        RenderPipeline.Builder b = RenderPipeline.builder().withLocation(Identifier.fromNamespaceAndPath("atw", SHADERS[kind] + of.getLocation().getNamespace() + "/" + of.getLocation().getPath()));
        b.withVertexShader(Identifier.fromNamespaceAndPath("atw", SHADERS[kind] + of.getVertexShader().getNamespace() + "/" + of.getVertexShader().getPath())).withFragmentShader(of.getFragmentShader());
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
        if (type != ShaderType.VERTEX || !id.getNamespace().equals("atw")) return null;
        int kind = id.getPath().startsWith(SHADERS[THING]) ? THING : id.getPath().startsWith(SHADERS[BODY]) ? BODY : -1;
        if (kind < 0) return null;
        if (NET.broken()) return null;
        try {
            String path = id.getPath().substring(SHADERS[kind].length()), own = game.apply(Identifier.fromNamespaceAndPath(path.substring(0, path.indexOf('/')), path.substring(path.indexOf('/') + 1)));
            return own == null ? null : kind == BODY ? CopyShader.bones(own, false) : CopyShader.blocks(own);
        } catch (RuntimeException | LinkageError error) { NET.stop(error); return null; }
    }

    // ---- Around the game's draws ----

    /** Before the game begins to draw this texture: nothing can be sent while it does. */
    public static void send(RenderType type) {
        ArrayList<Ride> rides = WAITING.get(type);
        if (NET.broken() || rides == null || rides.isEmpty() || rides.get(rides.size() - 1).sent) return;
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
            int align = Math.max(64, RenderSystem.getDevice().getUniformOffsetAlignment());
            GpuBuffer to = null;
            if (RUNS.waiting()) {
                boolean[] colored = new boolean[SHELF.models()];
                for (int i = 0; i < colored.length; i++) colored[i] = SHELF.model(i).type != null && SHELF.model(i).type.isOutline();
                ByteBuffer records = RUNS.blocks(align, colored);
                // A shader sees a whole block, also behind the last copy.
                to = buffer(records.remaining() + Runs.BLOCK * 64);
                RenderSystem.getDevice().createCommandEncoder().writeToBuffer(to.slice(0, records.remaining()), records);
            }
            ByteBuffer parts = BONES.write(align);
            int from = parts.hasRemaining() ? BLOCKS.send(parts, align) : 0;
            for (ArrayList<Ride> all : WAITING.values()) for (Ride ride : all) if (!ride.sent) { ride.sent = true; ride.records = to; ride.places = BLOCKS.now; ride.from = from; }
            RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS).getBuffer(SHELF.longest() / 4 * 6);
        } catch (RuntimeException | LinkageError error) { NET.stop(error); }
    }

    /** One long buffer for each of the last frames: each skin is drawn by itself, and most have only one body to send. */
    private static final class Blocks {
        private final List<ArrayList<GpuBuffer>> all = new ArrayList<>();
        private GpuBuffer now;
        private int end;
        Blocks() { for (int i = 0; i < RING; i++) all.add(new ArrayList<>()); }

        void frame() {
            ArrayList<GpuBuffer> mine = all.get(frame % RING);
            // It was too small last time: from now on one that holds everything.
            while (mine.size() > 1) mine.remove(0).close();
            now = mine.isEmpty() ? null : mine.get(0);
            end = 0;
        }

        /** Returns where it begins in {@link #now}. */
        int send(ByteBuffer what, int align) {
            int size = what.remaining();
            if (now == null || end + size + Bones.BLOCK * 64 > now.size()) {
                now = RenderSystem.getDevice().createBuffer(() -> "ATW copies, parts", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, Math.max(1 << 17, (end + size + Bones.BLOCK * 64) * 2));
                all.get(frame % RING).add(now);
                end = 0;
            }
            int at = end;
            RenderSystem.getDevice().createCommandEncoder().writeToBuffer(now.slice(at, size), what);
            end = (at + size + align - 1) / align * align;
            return at;
        }
    }
    private static final Blocks BLOCKS = new Blocks();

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

    private static boolean whole;

    /** The game's draw begins. When all it would draw are our faces without area, it gets our pipeline here and binds the rest for us: then the draw is ours, and not one more. */
    public static RenderPipeline pipeline(RenderType type, int faces) {
        whole = false;
        ArrayList<Ride> rides = NET.broken() ? null : WAITING.get(type);
        if (LOG) why("drawn: " + type.pipeline().getLocation());
        if (rides == null || rides.isEmpty()) return type.pipeline();
        try {
            int empty = 0;
            boolean things = false, bodies = false;
            for (Ride ride : rides) { empty += ride.empty; things |= !ride.runs.isEmpty(); bodies |= !ride.bodies.isEmpty(); }
            whole = empty == faces && things != bodies;
            return whole ? WAYS.get(type.pipeline()).ours[bodies ? BODY : THING] : type.pipeline();
        } catch (RuntimeException | LinkageError error) { whole = false; NET.stop(error); return type.pipeline(); }
    }

    /** Inside the game's draw, everything is bound. True when it was ours alone; else the game draws, and {@link #after} follows. */
    public static boolean instead(RenderType type, RenderPass pass) {
        if (!whole) return false;
        whole = false;
        try {
            ArrayList<Ride> rides = WAITING.get(type);
            for (Ride ride : rides) { things(ride, pass); bodies(ride, pass); }
            rides.clear();
        } catch (RuntimeException | LinkageError error) { NET.stop(error); }
        return true;
    }

    /** Right after a draw the game had corners of its own for. */
    public static void after(RenderType type, RenderPass pass) {
        ArrayList<Ride> rides = NET.broken() ? null : WAITING.get(type);
        if (rides == null || rides.isEmpty()) return;
        try {
            Way way = WAYS.get(type.pipeline());
            for (int kind = 0; kind < 2; kind++) {
                if (!way.good[kind]) continue;
                pass.setPipeline(way.ours[kind]);
                for (Ride ride : rides) if (kind == THING) things(ride, pass); else bodies(ride, pass);
            }
            rides.clear();
        } catch (RuntimeException | LinkageError error) { NET.stop(error); }
    }

    private static void order(RenderPass pass) {
        RenderSystem.AutoStorageIndexBuffer order = RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS);
        pass.setIndexBuffer(order.getBuffer(SHELF.longest() / 4 * 6), order.type());
    }

    private static void things(Ride ride, RenderPass pass) {
        if (ride.records == null || ride.runs.isEmpty()) return;
        order(pass);
        for (Runs.Run run : ride.runs) {
            Shelf.Model<RenderType, VertexFormat> model = SHELF.model(run.model);
            pass.setVertexBuffer(0, (GpuBuffer) model.store.buffer);
            for (int from = 0; from < run.count(); from += Runs.BLOCK) {
                pass.setUniform(BLOCK, ride.records.slice(run.first() + from * 64L, Runs.BLOCK * 64L));
                pass.drawIndexed(model.first, 0, model.corners / 4 * 6, Math.min(Runs.BLOCK, run.count() - from));
            }
        }
        if (!reported) { reported = true; Atw.log("Copies: things in hands ride along"); }
    }

    private static void bodies(Ride ride, RenderPass pass) {
        if (ride.places == null || ride.bodies.isEmpty()) return;
        order(pass);
        for (Bones.Run run : ride.bodies) {
            Shelf.Model<RenderType, VertexFormat> model = SHELF.model(run.model);
            pass.setVertexBuffer(0, (GpuBuffer) model.store.buffer);
            for (int from = 0; from < run.count(); from += run.most()) {
                pass.setUniform(BLOCK, ride.places.slice(ride.from + run.block(from), Bones.BLOCK * 64L));
                pass.drawIndexed(model.first, 0, model.corners / 4 * 6, Math.min(run.most(), run.count() - from));
            }
        }
        if (!met) { met = true; Atw.log("Copies: bodies ride along"); }
    }

    private static boolean met;

    /** After the world. */
    public static void worldDone() { world = false; }

    /** Before the world of a new frame. */
    public static void frame() {
        if (NET.broken()) {
            // Whatever we had is given back once, then nothing of ours is touched any more.
            if (closed) return;
            closed = true;
            try { tidy(); clear(); } catch (RuntimeException | LinkageError error) { Atw.log("Copies are off, and not all was given back: " + error); }
            return;
        }
        NET.run(CopiesOld::tidy);
        // Not known whether a pack draws: then the game does everything.
        pack = NET.ask(() -> Packs.IRIS && Shaded.pack(), true);
        NET.run(() -> { if (SHELF.stale()) clear(); });
    }

    private static void tidy() {
        frame++;
        if (LOG && frame % 300 == 0) {
            StringBuilder all = new StringBuilder("Copies, " + SHELF.models() + " models, " + WAYS.size() + " ways");
            WHY.forEach((reason, times) -> all.append(String.format(java.util.Locale.ROOT, "\n  %7.2f  %s", times / 300.0, reason)));
            WHY.clear();
            Atw.log(all.toString());
        }
        taken = 0;
        world = true;
        RUNS.clear();
        BONES.clear();
        BLOCKS.frame();
        for (ArrayList<Ride> rides : WAITING.values()) rides.clear();
    }

    private static void clear() {
        for (Shelf.Store<VertexFormat> store : SHELF.stores()) if (store.buffer != null) ((GpuBuffer) store.buffer).close();
        SHELF.clear();
        BODIES.clear();
        WAITING.clear();
    }

    /** Apart, so that Iris is only touched where it is. */
    private static final class Shaded {
        static boolean pack() { return net.irisshaders.iris.Iris.getPipelineManager().getPipelineNullable() instanceof net.irisshaders.iris.pipeline.IrisRenderingPipeline; }
    }
}
