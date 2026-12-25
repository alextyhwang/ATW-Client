//#only MC == 260401
package com.atw.modern.crowd;

import com.atw.fast.crowd.CopyShader;
import com.atw.fast.crowd.Runs;
import com.atw.modern.Atw;
import com.atw.modern.shaders.Packs;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.QuadInstance;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import net.minecraft.client.renderer.StagedVertexBuffer;
import net.minecraft.client.renderer.feature.ItemFeatureRenderer;
import net.minecraft.client.renderer.item.ItemStackRenderState.FoilType;
import net.minecraft.client.renderer.rendertype.PreparedRenderType;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;
import org.joml.Matrix4fc;

/**
 * Things in hands, on heads, on the ground and in frames, and their outlines: the corners of each lie on the graphics card once, and a frame only says where the copies are
 * ({@link Runs}). The game still owns the draws. For each texture it draws a shape without area, which binds everything as always, and inside that draw our copies follow with
 * the same pipeline but for its way in: a second buffer with one record per copy, and the game's own vertex shader with {@link #shader} around its attributes. So a resource
 * pack's shaders, fog, light and whatever Lunar or a mod does around a draw count for the copies too, on every renderer.
 * <p>Everything we do not know goes the game's way: first person, screens, moving or see-through textures, a shader pack, Lunar's own color for shining things.
 */
public final class Copies {
    /** The switch. Can change at any time. */
    public static boolean on = !"0".equals(System.getenv("ATW_COPIES"));

    /** What rides along with one of the game's draws. */
    public static final class Ride {
        final ArrayList<Runs.Run> runs = new ArrayList<>();
        GpuBuffer records;
    }

    /** On {@link StagedVertexBuffer.Draw}. */
    public interface Carrier { Ride atw$ride(boolean wanted); }

    /** The corners of one thing with one texture. */
    private static final class Model {
        final RenderType type;
        final Store store;
        final int first, corners;
        final float[] box;
        Model(RenderType type, Store store, int first, int corners, float[] box) { this.type = type; this.store = store; this.first = first; this.corners = corners; this.box = box; }
    }

    /** One thing as it can be asked for: shining or not, in these colors, or only its outline. */
    private static final class Look {
        FoilType foil;
        int[] tints;
        boolean outline, never;
        int asked, frame;
        int[] models;
        Look next;
    }

    /** All corners of one layout. */
    private static final class Store {
        final VertexFormat format;
        byte[] data = new byte[1 << 16];
        int end, sent;
        GpuBuffer buffer;
        Store(VertexFormat format) { this.format = format; }
    }

    private static final class Way { RenderPipeline copies; boolean good, bad; }

    private static final int MOST = 24 << 20, IDLE = 1200, RING = 6;
    private static final VertexFormat RECORD = VertexFormat.builder(1).addAttribute("AtwRow0", GpuFormat.RGBA32_FLOAT).addAttribute("AtwRow1", GpuFormat.RGBA32_FLOAT)
            .addAttribute("AtwRow2", GpuFormat.RGBA32_FLOAT).addAttribute("AtwLight", GpuFormat.RG16_SINT).addAttribute("AtwOverlay", GpuFormat.RG16_SINT)
            .addAttribute("AtwColor", GpuFormat.RGBA8_UNORM).build();
    private static final Map<List<BakedQuad>, Look> LOOKS = new IdentityHashMap<>();
    private static final ArrayList<Model> MODELS = new ArrayList<>();
    private static final Map<VertexFormat, Store> STORES = new IdentityHashMap<>();
    private static final Map<RenderPipeline, Way> WAYS = new IdentityHashMap<>();
    private static final Runs RUNS = new Runs();
    private static final ArrayList<Ride> WAITING = new ArrayList<>();
    private static final List<ArrayList<GpuBuffer>> FREE = new ArrayList<>();
    static { for (int i = 0; i < RING; i++) FREE.add(new ArrayList<>()); }
    private static final QuadInstance FLAT = new QuadInstance();
    private static final PoseStack.Pose STRAIGHT = new PoseStack().last(), POINT;
    static { PoseStack none = new PoseStack(); none.last().pose().scale(0); POINT = none.last(); }

    /** With -Datw.copies.log=true: how often a frame something went the game's way, by reason, every few seconds in the log. */
    private static final boolean LOG = Boolean.getBoolean("atw.copies.log");
    private static final java.util.TreeMap<String, Integer> WHY = new java.util.TreeMap<>();
    private static boolean why(String reason) { if (LOG) WHY.merge(reason, 1, Integer::sum); return false; }

    private static boolean broken, reported, pack = true;
    private static int frame, longest, taken;
    /** The draw the game asked corners for last, and the one it is about to do. */
    private static StagedVertexBuffer.Draw building;
    private static Ride next;
    private static Object nextInfo;

    /** Lunar's own: an outline that ends where something stands before it, and a color of the player's choice for what shines. */
    private static final MethodHandle DEPTH = lunar(ItemFeatureRenderer.Submit.class, "lunar$isGlowWithDepth", true), RECOLORED = lunar(ItemFeatureRenderer.class, "lunar$replaceGlint", false);

    private Copies() {}

    private static MethodHandle lunar(Class<?> in, String name, boolean method) {
        try {
            MethodHandles.Lookup all = MethodHandles.lookup();
            MethodHandle found;
            if (method) found = all.unreflect(open(in.getDeclaredMethod(name)));
            else found = all.unreflectGetter(open(in.getDeclaredField(name)));
            return found.asType(java.lang.invoke.MethodType.methodType(boolean.class, Object.class));
        } catch (ReflectiveOperationException | RuntimeException none) { return null; }
    }

    private static <T extends java.lang.reflect.AccessibleObject> T open(T what) { what.setAccessible(true); return what; }

    private static boolean asked(MethodHandle question, Object of) {
        if (question == null) return false;
        try { return (boolean) question.invokeExact(of); } catch (Throwable unknown) { return true; }
    }

    /** True when this thing rides along, false when the game has to do it. */
    public static boolean take(ItemFeatureRenderer renderer, ItemFeatureRenderer.Submit submit, boolean outline, Function<RenderType, VertexConsumer> corners) {
        if (!on || broken || pack || !RenderSystem.isRenderingLevel) return LOG && on && why(broken ? "broken" : pack ? "a shader pack" : "not the world");
        ItemDisplayContext where = submit.displayContext();
        if (where == ItemDisplayContext.GUI || where.firstPerson() || submit.quads().isEmpty()) return why("in " + where);
        try {
            if (outline && asked(DEPTH, submit) || !outline && submit.foilType() == FoilType.STANDARD && asked(RECOLORED, renderer)) return why("Lunar's own look");
            Look look = look(submit, outline);
            if (look.never) return why("cannot be kept: " + submit.quads().get(0).materialInfo().sprite().contents().name());
            look.frame = frame;
            if (look.models == null) {
                // What is only there for a moment is not worth keeping.
                if (++look.asked < 3) return why("new");
                build(submit, look);
                if (look.never) return false;
            }
            for (int model : look.models) if (!way(MODELS.get(model).type)) return why("no way yet for " + ((TypeAccess) (Object) MODELS.get(model).type).atw$pipeline().getLocation() + " @" + Integer.toHexString(System.identityHashCode(((TypeAccess) (Object) MODELS.get(model).type).atw$pipeline())));
            Matrix4fc m = submit.pose().pose();
            for (int number : look.models) {
                Model model = MODELS.get(number);
                VertexConsumer out = corners.apply(model.type);
                Ride ride = ((Carrier) building).atw$ride(true);
                if (outline) corners(out, m, model.box);
                else if (ride.runs.isEmpty()) quad(out, POINT, submit.quads().get(0), submit.foilType());
                if (ride.runs.isEmpty()) WAITING.add(ride);
                Runs.Run run = RUNS.of(ride.runs, number);
                int at = run.add(submit.lightCoords(), submit.overlayCoords(), rgba(submit.outlineColor()));
                run.row(at, m.m00(), m.m10(), m.m20(), m.m30());
                run.row(at + 4, m.m01(), m.m11(), m.m21(), m.m31());
                run.row(at + 8, m.m02(), m.m12(), m.m22(), m.m32());
            }
            if (LOG) why("rides along");
            return true;
        } catch (RuntimeException | LinkageError error) { stop(error); return false; }
    }

    private static int rgba(int argb) { return argb & 0xFF00FF00 | argb >> 16 & 255 | (argb & 255) << 16; }

    private static Look look(ItemFeatureRenderer.Submit submit, boolean outline) {
        FoilType foil = outline ? FoilType.NONE : submit.foilType();
        Look first = LOOKS.get(submit.quads());
        int many = 0;
        for (Look look = first; look != null; look = look.next, many++)
            if (look.outline == outline && look.foil == foil && (outline || Arrays.equals(look.tints, submit.tintLayers()))) return look;
        Look look = new Look();
        look.outline = outline;
        look.foil = foil;
        look.tints = submit.tintLayers().clone();
        // Somebody changes the colors all the time.
        look.never = many > 60;
        if (look.never) return look;
        look.next = first;
        LOOKS.put(submit.quads(), look);
        return look;
    }

    /** Lets the game write the corners once, standing straight, without light. */
    private static void build(ItemFeatureRenderer.Submit submit, Look look) {
        look.never = true;
        ArrayList<RenderType> types = new ArrayList<>();
        for (BakedQuad quad : submit.quads()) {
            RenderType type = type(quad, look);
            if (type == null) continue;
            // Moving pictures only move while somebody says that they are seen, and see-through ones have to be sorted.
            if (quad.materialInfo().sprite().contents().isAnimated() || !look.outline && type.sortOnUpload() || type.primitiveTopology() != PrimitiveTopology.QUADS) return;
            if (!types.contains(type)) types.add(type);
        }
        int[] models = new int[types.size()];
        FLAT.setLightCoords(0);
        FLAT.setOverlayCoords(0);
        for (int i = 0; i < models.length; i++) {
            RenderType type = types.get(i);
            float[] box = {9e9F, 9e9F, 9e9F, -9e9F, -9e9F, -9e9F};
            try (ByteBufferBuilder room = new ByteBufferBuilder(1 << 14)) {
                BufferBuilder out = new BufferBuilder(room, PrimitiveTopology.QUADS, type.format());
                for (BakedQuad quad : submit.quads()) {
                    if (type(quad, look) != type) continue;
                    int tint = quad.materialInfo().tintIndex();
                    FLAT.setColor(look.outline || !quad.materialInfo().isTinted() || tint < 0 || tint >= look.tints.length ? -1 : look.tints[tint]);
                    quad(out, STRAIGHT, quad, look.foil);
                    for (int c = 0; c < 4; c++) for (int k = 0; k < 3; k++) {
                        float at = quad.position(c).get(k);
                        box[k] = Math.min(box[k], at);
                        box[k + 3] = Math.max(box[k + 3], at);
                    }
                }
                try (MeshData mesh = out.buildOrThrow()) {
                    if (mesh.vertexBuffer().remaining() != mesh.drawState().vertexCount() * type.format().getVertexSize()) return;
                    Store store = STORES.computeIfAbsent(type.format(), Store::new);
                    ByteBuffer corners = mesh.vertexBuffer();
                    int size = corners.remaining(), many = mesh.drawState().vertexCount();
                    if (store.end + size > MOST) return;
                    if (store.end + size > store.data.length) store.data = Arrays.copyOf(store.data, Math.max(store.data.length * 2, store.end + size));
                    corners.get(store.data, store.end, size);
                    models[i] = MODELS.size();
                    MODELS.add(new Model(type, store, store.end / type.format().getVertexSize(), many, box));
                    store.end += size;
                    longest = Math.max(longest, many / 4 * 6);
                }
            }
        }
        look.models = models;
        look.never = false;
    }

    private static RenderType type(BakedQuad quad, Look look) {
        BakedQuad.MaterialInfo of = quad.materialInfo();
        if (look.outline) return of.itemRenderType().outline().orElse(null);
        return look.foil == FoilType.NONE ? of.itemRenderType() : look.foil == FoilType.STANDARD ? of.itemGlintRenderType() : of.itemGlintSpecialRenderType();
    }

    /** The game's own corners of a quad. */
    private static void quad(VertexConsumer out, PoseStack.Pose pose, BakedQuad quad, FoilType foil) {
        if (foil == FoilType.SPECIAL) out.putBakedQuadWithGlint(pose, quad, FLAT, STRAIGHT);
        else out.putBakedQuad(pose, quad, FLAT);
    }

    /** Where the thing is, as lines without area from corner to corner of its box: Lunar measures from them how much of the picture the outlines need. */
    private static void corners(VertexConsumer out, Matrix4fc m, float[] box) {
        for (int line = 0; line < 4; line++) {
            float ax = box[0], ay = line < 2 ? box[1] : box[4], az = (line & 1) == 0 ? box[2] : box[5], bx = box[3], by = line < 2 ? box[4] : box[1], bz = (line & 1) == 0 ? box[5] : box[2];
            for (int c = 0; c < 4; c++) {
                boolean far = c == 1 || c == 2;
                float x = far ? bx : ax, y = far ? by : ay, z = far ? bz : az;
                out.addVertex(m.m00() * x + m.m10() * y + m.m20() * z + m.m30(), m.m01() * x + m.m11() * y + m.m21() * z + m.m31(), m.m02() * x + m.m12() * y + m.m22() * z + m.m32(),
                        -1, 0, 0, OverlayTexture.NO_OVERLAY, 0, 0, 1, 0);
            }
        }
    }

    /** Whether our way of drawing with this pipeline is there. The first time the game still draws, and we try ours beside it ({@link #draw}). */
    private static boolean way(RenderType type) {
        RenderPipeline own = ((TypeAccess) (Object) type).atw$pipeline();
        Way way = WAYS.get(own);
        if (way == null) WAYS.put(own, way = new Way());
        return way.good;
    }

    /** For the pipeline of a {@link RenderType}. */
    public interface TypeAccess { RenderPipeline atw$pipeline(); }

    private static RenderPipeline copies(RenderPipeline of) {
        RenderPipeline.Builder b = RenderPipeline.builder().withLocation(Identifier.fromNamespaceAndPath("atw", "copies/" + of.getLocation().getNamespace() + "/" + of.getLocation().getPath()));
        Identifier vertex = of.getShaders().get(ShaderType.VERTEX);
        b.withVertexShader(Identifier.fromNamespaceAndPath("atw", SHADER + vertex.getNamespace() + "/" + vertex.getPath()));
        b.withFragmentShader(of.getShaders().get(ShaderType.FRAGMENT));
        for (Map.Entry<String, String> value : of.getShaderDefines().values().entrySet()) ((DefineAccess) b).atw$define(value.getKey(), value.getValue());
        for (String flag : of.getShaderDefines().flags()) b.withShaderDefine(flag);
        for (BindGroupLayout layout : of.getBindGroupLayouts()) b.withBindGroupLayout(layout);
        List<ColorTargetState> colors = of.getColorTargetStates();
        for (int i = 0; i < colors.size(); i++) if (colors.get(i) == null) b.withUnusedColorTargetState(i); else b.withColorTargetState(i, colors.get(i));
        return b.withDepthStencilState(Optional.ofNullable(of.getDepthStencilState())).withPolygonMode(of.getPolygonMode()).withCull(of.isCull()).withPrimitiveTopology(of.getPrimitiveTopology())
                .withPushConstantSize(of.pushConstantSize()).withVertexBinding(0, of.getVertexFormatBinding(0)).withVertexBinding(1, RECORD).build();
    }

    /** For a value of a shader's define that is neither a whole number nor a fraction. */
    public interface DefineAccess { void atw$define(String key, String value); }

    // ---- The shader ----

    private static final String SHADER = "copies/";

    /** The source of one of our vertex shaders, made from the game's (or a resource pack's), or null when the name is not ours. */
    public static String shader(Identifier id, ShaderType type, Function<Identifier, String> game) {
        if (type != ShaderType.VERTEX || !id.getNamespace().equals("atw") || !id.getPath().startsWith(SHADER)) return null;
        String path = id.getPath().substring(SHADER.length()), own = game.apply(Identifier.fromNamespaceAndPath(path.substring(0, path.indexOf('/')), path.substring(path.indexOf('/') + 1)));
        return own == null ? null : CopyShader.around(own);
    }

    // ---- Around the game's draws ----

    /** The game begins or goes on with a draw's corners. */
    public static void building(StagedVertexBuffer.Draw draw) { building = draw; }

    /** Before the game sends its corners, and before any drawing. */
    public static void send() {
        if (WAITING.isEmpty() || broken) return;
        try {
            for (Store store : STORES.values()) if (store.sent < store.end) {
                if (store.buffer == null || store.buffer.size() < store.end) {
                    if (store.buffer != null) store.buffer.close();
                    store.buffer = RenderSystem.getDevice().createBuffer(() -> "ATW copies, corners", GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_COPY_DST, Math.max(1 << 18, store.data.length));
                    store.sent = 0;
                }
                ByteBuffer more = ByteBuffer.allocateDirect(store.end - store.sent).put(store.data, store.sent, store.end - store.sent).flip();
                RenderSystem.getDevice().createCommandEncoder().writeToBuffer(store.buffer.slice(store.sent, more.remaining()), more);
                store.sent = store.end;
            }
            ByteBuffer records = RUNS.write();
            GpuBuffer to = buffer(records.remaining());
            RenderSystem.getDevice().createCommandEncoder().writeToBuffer(to.slice(0, records.remaining()), records);
            for (Ride ride : WAITING) ride.records = to;
            RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS).getBuffer(longest);
        } catch (RuntimeException | LinkageError error) { stop(error); }
        WAITING.clear();
    }

    /** One that nobody has drawn from for some frames. */
    private static GpuBuffer buffer(int size) {
        ArrayList<GpuBuffer> mine = FREE.get(frame % RING);
        while (taken < mine.size()) {
            GpuBuffer old = mine.get(taken);
            if (old.size() >= size) { taken++; return old; }
            old.close();
            mine.remove(taken);
        }
        GpuBuffer made = RenderSystem.getDevice().createBuffer(() -> "ATW copies, places", GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_COPY_DST, Math.max(1 << 14, size * 2));
        mine.add(made);
        taken++;
        return made;
    }

    /** The game is about to do this draw. */
    public static void next(StagedVertexBuffer.Draw draw, Object info) {
        next = ((Carrier) draw).atw$ride(false);
        nextInfo = info;
    }

    /** Inside a draw of the game, right after its own. */
    public static void draw(PreparedRenderType type, Object info, RenderPass pass, RenderPipeline own) {
        if (broken || WAYS.isEmpty()) return;
        try {
            Way way = WAYS.get(own);
            if (LOG) why("drawn: " + own.getLocation() + (way == null ? "" : way.good ? " good" : " new") + " @" + Integer.toHexString(System.identityHashCode(own)));
            if (way == null) return;
            if (way.copies == null) {
                way.copies = copies(own);
                way.good = RenderSystem.getCompiledPipelineNullable(way.copies, pass.activeSubpass()) != null;
                way.bad = !way.good;
                if (way.bad) Atw.log("Copies: " + own.getLocation() + " stays with the game");
            }
            Ride ride = info == nextInfo ? next : null;
            if (ride == null || ride.records == null) return;
            CompiledRenderPipeline compiled = RenderSystem.getCompiledPipelineNullable(way.copies, pass.activeSubpass());
            if (compiled == null) throw new IllegalStateException("no pipeline for " + own.getLocation());
            pass.setPipeline(compiled);
            RenderSystem.bindDefaultUniforms(pass);
            pass.setUniform("DynamicTransforms", type.dynamicTransforms());
            for (PreparedRenderType.Texture texture : type.textures()) pass.setUniform(texture.name(), texture.textureView(), texture.sampler());
            RenderSystem.AutoStorageIndexBuffer order = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
            pass.setIndexBuffer(order.getBuffer(longest), order.type());
            pass.setVertexBuffer(1, ride.records.slice());
            Store bound = null;
            for (Runs.Run run : ride.runs) {
                Model model = MODELS.get(run.model);
                if (model.store != bound) pass.setVertexBuffer(0, (bound = model.store).buffer.slice());
                pass.drawIndexed(model.corners / 4 * 6, run.count(), 0, model.first, run.first());
            }
            if (!reported) { reported = true; Atw.log("Copies: things in hands ride along"); }
        } catch (RuntimeException | LinkageError error) { stop(error); }
        finally { if (info == nextInfo) { next = null; nextInfo = null; } }
    }

    /** The frame is out. */
    public static void frame() {
        frame++;
        if (LOG && frame % 300 == 0) {
            StringBuilder all = new StringBuilder("Copies, " + MODELS.size() + " models, " + WAYS.size() + " ways");
            WHY.forEach((reason, times) -> all.append(String.format(java.util.Locale.ROOT, "\n  %7.2f  %s", times / 300.0, reason)));
            WHY.clear();
            Atw.log(all.toString());
        }
        taken = 0;
        RUNS.clear();
        WAITING.clear();
        pack = Packs.IRIS && Shaded.pack();
        if (frame % IDLE != 0 || LOOKS.isEmpty()) return;
        // Everything new from time to time when much of it is not seen any more, as after a change of resource packs.
        int idle = 0, all = 0;
        for (Look first : LOOKS.values()) for (Look look = first; look != null; look = look.next) { all++; if (frame - look.frame > IDLE) idle++; }
        if (idle * 2 > all) forget();
    }

    private static void forget() {
        LOOKS.clear();
        MODELS.clear();
        for (Store store : STORES.values()) if (store.buffer != null) store.buffer.close();
        STORES.clear();
        longest = 0;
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
