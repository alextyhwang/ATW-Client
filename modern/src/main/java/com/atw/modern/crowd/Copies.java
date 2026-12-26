//#only MC >= 260200
package com.atw.modern.crowd;

import com.atw.fast.crowd.Bones;
import com.atw.fast.crowd.CopyShader;
import com.atw.fast.crowd.Net;
import com.atw.fast.crowd.Runs;
import com.atw.fast.crowd.Shelf;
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
import com.mojang.renderpearl.api.pipeline.UniformType;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.object.armorstand.ArmorStandModel;
import net.minecraft.client.model.player.PlayerModel;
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
 * Things in hands, on heads, on the ground and in frames, the bodies of players and stands, and the outlines of all these: the corners of each lie on the graphics card once, and
 * a frame only says where the copies are ({@link Runs}) or, for a body, where each of its parts is ({@link Bones}). The game still owns the draws. For each texture it draws a shape without area, which binds everything as always, and inside that draw our copies follow with
 * the same pipeline but for its way in: a second buffer with one record per copy, and the game's own vertex shader with {@link #shader} around its attributes. So a resource
 * pack's shaders, fog, light and whatever Lunar or a mod does around a draw count for the copies too, on every renderer.
 * <p>Everything we do not know goes the game's way: first person, screens, moving or see-through textures, a shader pack, Lunar's own color for shining things.
 */
public final class Copies {
    /** The switch. Can change at any time. By itself only on the versions it was measured on, on a Mac those that draw with Metal; ATW_COPIES=1 or 0 says otherwise. */
    //#if MC == 260400
    public static boolean on = "1".equals(System.getenv("ATW_COPIES"));
    //#elif MC >= 260300
    public static boolean on = !"0".equals(System.getenv("ATW_COPIES"));
    //#else
    public static boolean on = com.atw.modern.Atw.MAC ? "1".equals(System.getenv("ATW_COPIES")) : !"0".equals(System.getenv("ATW_COPIES"));
    //#endif

    /** The same for bodies alone. */
    public static boolean bodies = "1".equals(System.getenv("ATW_COPIES_BODIES"));

    /** Whether player and armor-stand outlines use a box copy instead of the game's second model draw. */
    public static boolean bodyOutlines = "1".equals(System.getenv("ATW_COPIES_BODY_OUTLINES"));

    /** What rides along with one of the game's draws. */
    public static final class Ride {
        final ArrayList<Runs.Run> runs = new ArrayList<>();
        final ArrayList<Bones.Run> bodies = new ArrayList<>();
        GpuBuffer records, places;
        /** Faces without area the game has from us. When it has no others, its draw becomes ours. */
        int empty;
    }

    /** On {@link StagedVertexBuffer.Draw}. */
    public interface Carrier { Ride atw$ride(boolean wanted); }

    /** Our two ways of drawing with one of the game's pipelines: things, and bodies. */
    private static final class Way {
        final RenderPipeline[] ours = new RenderPipeline[2];
        final boolean[] asked = new boolean[2], good = new boolean[2];
    }
    private static final int THING = 0, BODY = 1;

    private static final int RING = 6;
    private static final VertexFormat RECORD = VertexFormat.builder(1).addAttribute("AtwRow0", GpuFormat.RGBA32_FLOAT).addAttribute("AtwRow1", GpuFormat.RGBA32_FLOAT)
            .addAttribute("AtwRow2", GpuFormat.RGBA32_FLOAT).addAttribute("AtwLight", GpuFormat.RG16_SINT).addAttribute("AtwOverlay", GpuFormat.RG16_SINT)
            .addAttribute("AtwColor", GpuFormat.RGBA8_UNORM).build();
    private static final VertexFormat NUMBER = VertexFormat.builder(1).addAttribute("AtwNumber", GpuFormat.R32_SINT).build();
    private static final BindGroupLayout PLACES = BindGroupLayout.builder().withUniform("AtwCopies", UniformType.UNIFORM_BUFFER).build();
    private static final Shelf<RenderType, VertexFormat> SHELF = new Shelf<>();
    private static final String OUTLINE = "outline";
    private static final Map<RenderPipeline, Way> WAYS = new IdentityHashMap<>();
    private static final Map<RenderType, Integer> OUTLINE_BOXES = new IdentityHashMap<>();
    private static final int[] NONE = {};
    private static final Runs RUNS = new Runs();
    private static final Bones BONES = new Bones();
    private static final Map<ModelPart, Body> BODIES = new IdentityHashMap<>();
    private static final ArrayList<Ride> WAITING = new ArrayList<>();
    private static final Ring RECORDS = new Ring("ATW copies, places", GpuBuffer.USAGE_VERTEX), BLOCKS = new Ring("ATW copies, parts", GpuBuffer.USAGE_UNIFORM);
    /** 0, 1, 2 and so on, one for each copy in a block. */
    private static GpuBuffer numbers;
    private static final QuadInstance FLAT = new QuadInstance();
    private static final PoseStack.Pose STRAIGHT = new PoseStack().last(), POINT;
    static { PoseStack none = new PoseStack(); none.last().pose().scale(0); POINT = none.last(); }

    /** With -Datw.copies.log=true: how often a frame something went the game's way, by reason, every few seconds in the log. */
    private static final boolean LOG = Boolean.getBoolean("atw.copies.log");
    private static final java.util.TreeMap<String, Integer> WHY = new java.util.TreeMap<>();
    private static boolean why(String reason) { if (LOG) WHY.merge(reason, 1, Integer::sum); return false; }

    private static boolean reported, pack = true, closed;
    private static final Net NET = new Net(error -> Atw.log("Copies are off, the game draws all things: " + error));
    private static int frame;
    /** The draw the game asked corners for last, where it writes them and with which type, and the draw it is about to do. */
    private static StagedVertexBuffer.Draw building;
    private static VertexConsumer builder, written;
    private static RenderType writtenType;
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

    /** Whether the world is being drawn, not a screen. */
    //#if MC >= 260300
    private static boolean world() { return RenderSystem.isRenderingLevel; }
    //#else
    private static boolean world() { return level; }

    public static boolean level;
    //#endif

    /** True when this thing rides along, false when the game has to do it. */
    public static boolean take(ItemFeatureRenderer renderer, ItemFeatureRenderer.Submit submit, boolean outline, Function<RenderType, VertexConsumer> corners) {
        if (!on || NET.broken() || pack || !world()) return LOG && on && why(NET.broken() ? "broken" : pack ? "a shader pack" : "not the world");
        ItemDisplayContext where = submit.displayContext();
        if (where == ItemDisplayContext.GUI || where.firstPerson() || submit.quads().isEmpty()) return why("in " + where);
        //#if MC < 260300
        // The shine is a second draw of the same corners at the very same depth, so both have to go one way.
        if (!outline && submit.foilType() != FoilType.NONE) return why("shines");
        //#endif
        try {
            if (outline && asked(DEPTH, submit) || !outline && submit.foilType() == FoilType.STANDARD && asked(RECOLORED, renderer)) return why("Lunar's own look");
            //#if MC >= 260300
            Shelf.Look look = SHELF.look(submit.quads(), outline ? OUTLINE : submit.foilType(), outline ? NONE : submit.tintLayers());
            //#else
            // Whoever holds something fills a list of their own there, so the faces in it say what it is.
            Shelf.Look look = SHELF.lookInto(submit.quads(), outline ? OUTLINE : submit.foilType(), outline ? NONE : submit.tintLayers());
            //#endif
            if (look.never) return why("cannot be kept: " + submit.quads().get(0).materialInfo().sprite().contents().name());
            if (look.models == null) {
                if (!look.wanted()) return why("new");
                build(submit, look, outline);
                if (look.never) return false;
            }
            for (int model : look.models) if (!way(SHELF.model(model).type, THING)) return why("no way yet for " + ((TypeAccess) (Object) SHELF.model(model).type).atw$pipeline().getLocation() + " @" + Integer.toHexString(System.identityHashCode(((TypeAccess) (Object) SHELF.model(model).type).atw$pipeline())));
            // Asked before the first copy is noted: the game then writes all of it.
            if (look.models.length > 0 && !games(corners.apply(SHELF.model(look.models[0]).type))) return false;
            Matrix4fc m = submit.pose().pose();
            for (int number : look.models) {
                Shelf.Model<RenderType, VertexFormat> model = SHELF.model(number);
                VertexConsumer out = corners.apply(model.type);
                if (!games(out)) return false;
                Ride ride = ride();
                if (outline) { corners(out, m, model.box); ride.empty += 4; }
                else if (ride.runs.isEmpty()) { quad(out, POINT, submit.quads().get(0), submit.foilType()); ride.empty++; }
                Runs.Run run = RUNS.of(ride.runs, number);
                int at = run.add(submit.lightCoords(), submit.overlayCoords(), rgba(submit.outlineColor()));
                run.row(at, m.m00(), m.m10(), m.m20(), m.m30());
                run.row(at + 4, m.m01(), m.m11(), m.m21(), m.m31());
                run.row(at + 8, m.m02(), m.m12(), m.m22(), m.m32());
            }
            if (LOG) why("rides along");
            return true;
        } catch (RuntimeException | LinkageError error) { NET.stop(error); return false; }
    }

    /** What rides along with the draw the game asked corners for last. */
    private static Ride ride() {
        Ride ride = ((Carrier) building).atw$ride(true);
        if (ride.runs.isEmpty() && ride.bodies.isEmpty()) WAITING.add(ride);
        return ride;
    }

    // ---- Bodies ----

    /** The game writes corners of this type there. A mod can have changed the type. */
    public static void writing(RenderType type, VertexConsumer to) { writtenType = type; written = to; }

    /** The game wants the corners of this model, everybody has turned and hidden its parts. True when it rides along. */
    public static boolean take(Model<?> model, PoseStack pose, VertexConsumer out, int light, int overlay, int color) {
        // Somebody who writes elsewhere, or changes the corners on their way, is none of ours.
        if (!on || (!bodies && !(bodyOutlines && writtenType != null && writtenType.isOutline())) || NET.broken() || pack || out != written || !world()) return false;
        if (model.getClass() != PlayerModel.class && !(model instanceof ArmorStandModel)) return why("no body we know: " + model.getClass().getSimpleName());
        RenderType type = writtenType;
        boolean outline = type.isOutline();
        try {
            if (!games(out)) return false;
            if (type.primitiveTopology() != PrimitiveTopology.QUADS) return false;
            if (!outline && type.sortOnUpload()) {
                if (color >>> 24 != 255 || improved()) return why("a body to look through");
                if (!Skins.clear(((TypeAccess) (Object) type).atw$picture())) return why("a skin to look through, or nobody knows");
            }
            if (Emissive.shines(out)) return why("a skin that shines");
            Body body = BODIES.get(model.root());
            if (body == null) {
                if (BODIES.containsKey(model.root())) return why("a model built in another way");
                BODIES.put(model.root(), body = Body.of(model.root()));
                if (body == null) return false;
            }
            if (!body.same()) { BODIES.put(model.root(), null); return why("a model somebody changes"); }
            if (outline && bodyOutlines) return outlineBox(body, type, pose, out, light, overlay, color);
            Shelf.Look look = SHELF.look(model.root(), type.format(), NONE);
            if (look.never) return false;
            if (look.models == null && !build(body, type, look)) return false;
            if (!way(type, BODY)) return why("no way yet for " + ((TypeAccess) (Object) type).atw$pipeline().getLocation());
            // Nobody sees any part of it: the game would write nothing either.
            if (!body.stand(pose.last().pose())) return true;
            Ride ride = ride();
            if (outline) {
                body.around(AROUND);
                corners(out, STRAIGHT.pose(), AROUND);
                ride.empty += 4;
            } else if (ride.bodies.isEmpty()) {
                for (int i = 0; i < 4; i++) out.addVertex(0, 0, 0, -1, 0, 0, overlay, light, 0, 1, 0);
                ride.empty++;
            }
            BONES.of(ride.bodies, look.models[0], body.parts()).add(body.m, body.seen, light, overlay, color);
            if (LOG) why("bodies ride along");
            return true;
        } catch (RuntimeException | LinkageError error) { NET.stop(error); return false; }
    }

    private static boolean improved() {
        //#if MC >= 260300
        return Minecraft.getInstance().gameRenderer.useImprovedTransparency();
        //#else
        return Minecraft.getInstance().options.improvedTransparency().get();
        //#endif
    }

    private static final float[] AROUND = new float[6];
    private static final float[] UNIT_BOX = {-1, -1, -1, 1, 1, 1};

    /** Records one transformed box for an outline. The outline shader still applies the game's depth and color rules. */
    private static boolean outlineBox(Body body, RenderType type, PoseStack pose, VertexConsumer out, int light, int overlay, int color) {
        if (!games(out) || type.primitiveTopology() != PrimitiveTopology.QUADS || !way(type, THING)) return false;
        if (!body.stand(pose.last().pose())) return true;
        body.around(AROUND);
        int model = outlineBox(type);
        if (model < 0) return false;
        Ride ride = ride();
        Runs.Run run = RUNS.of(ride.runs, model);
        int at = run.add(light, overlay, rgba(color));
        float x = (AROUND[0] + AROUND[3]) * 0.5F, y = (AROUND[1] + AROUND[4]) * 0.5F, z = (AROUND[2] + AROUND[5]) * 0.5F;
        run.row(at, (AROUND[3] - AROUND[0]) * 0.5F, 0, 0, x);
        run.row(at + 4, 0, (AROUND[4] - AROUND[1]) * 0.5F, 0, y);
        run.row(at + 8, 0, 0, (AROUND[5] - AROUND[2]) * 0.5F, z);
        ride.empty += 4;
        if (LOG) why("body outline box");
        return true;
    }

    /** One unit box per outline render type, shared by every player and armor stand. */
    private static int outlineBox(RenderType type) {
        Integer old = OUTLINE_BOXES.get(type);
        if (old != null) return old;
        try (ByteBufferBuilder room = new ByteBufferBuilder(1 << 12)) {
            BufferBuilder made = new BufferBuilder(room, PrimitiveTopology.QUADS, type.format());
            corners(made, STRAIGHT.pose(), UNIT_BOX);
            try (MeshData mesh = made.buildOrThrow()) {
                if (mesh.vertexBuffer().remaining() != mesh.drawState().vertexCount() * type.format().getVertexSize()) return -1;
                int number = SHELF.put(type, type.format(), type.format().getVertexSize(), mesh.vertexBuffer(), UNIT_BOX);
                if (number >= 0) OUTLINE_BOXES.put(type, number);
                return number;
            }
        } catch (RuntimeException | LinkageError error) {
            NET.stop(error);
            return -1;
        }
    }

    private static boolean build(Body body, RenderType type, Shelf.Look look) {
        look.never = true;
        try (ByteBufferBuilder room = new ByteBufferBuilder(1 << 14)) {
            BufferBuilder out = new BufferBuilder(room, PrimitiveTopology.QUADS, type.format());
            body.corners(out);
            try (MeshData mesh = out.buildOrThrow()) {
                if (mesh.vertexBuffer().remaining() != mesh.drawState().vertexCount() * type.format().getVertexSize()) return false;
                int number = SHELF.put(null, type.format(), type.format().getVertexSize(), mesh.vertexBuffer(), null);
                if (number < 0) return false;
                look.models = new int[]{number};
            }
        }
        look.never = false;
        return true;
    }

    private static int rgba(int argb) { return argb & 0xFF00FF00 | argb >> 16 & 255 | (argb & 255) << 16; }

    /** Lets the game write the corners once, standing straight, without light. */
    private static void build(ItemFeatureRenderer.Submit submit, Shelf.Look look, boolean outline) {
        look.never = true;
        ArrayList<RenderType> types = new ArrayList<>();
        for (BakedQuad quad : submit.quads()) {
            RenderType type = type(quad, submit.foilType(), outline);
            if (type == null) continue;
            // Moving pictures only move while somebody says that they are seen, and see-through ones have to be sorted.
            if (quad.materialInfo().sprite().contents().isAnimated() || !outline && type.sortOnUpload() || type.primitiveTopology() != PrimitiveTopology.QUADS) return;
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
                    if (type(quad, submit.foilType(), outline) != type) continue;
                    int tint = quad.materialInfo().tintIndex();
                    int color = outline || !quad.materialInfo().isTinted() || tint < 0 || tint >= look.tints().length ? -1 : look.tints()[tint];
                    //#if MC >= 260400
                    FLAT.setColor(color);
                    //#else
                    for (int c = 0; c < 4; c++) FLAT.setColor(c, color);
                    //#endif
                    quad(out, STRAIGHT, quad, outline ? FoilType.NONE : submit.foilType());
                    for (int c = 0; c < 4; c++) for (int k = 0; k < 3; k++) {
                        float at = quad.position(c).get(k);
                        box[k] = Math.min(box[k], at);
                        box[k + 3] = Math.max(box[k + 3], at);
                    }
                }
                try (MeshData mesh = out.buildOrThrow()) {
                    if (mesh.vertexBuffer().remaining() != mesh.drawState().vertexCount() * type.format().getVertexSize()) return;
                    models[i] = SHELF.put(type, type.format(), type.format().getVertexSize(), mesh.vertexBuffer(), box);
                    if (models[i] < 0) return;
                }
            }
        }
        look.models = models;
        look.never = false;
    }

    private static RenderType type(BakedQuad quad, FoilType foil, boolean outline) {
        BakedQuad.MaterialInfo of = quad.materialInfo();
        if (outline) return of.itemRenderType().outline().orElse(null);
        //#if MC >= 260300
        return foil == FoilType.NONE ? of.itemRenderType() : foil == FoilType.STANDARD ? of.itemGlintRenderType() : of.itemGlintSpecialRenderType();
        //#else
        return of.itemRenderType();
        //#endif
    }

    /** The game's own corners of a quad. */
    private static void quad(VertexConsumer out, PoseStack.Pose pose, BakedQuad quad, FoilType foil) {
        //#if MC >= 260300
        if (foil == FoilType.SPECIAL) { out.putBakedQuadWithGlint(pose, quad, FLAT, STRAIGHT); return; }
        //#endif
        out.putBakedQuad(pose, quad, FLAT);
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
    private static boolean way(RenderType type, int kind) {
        RenderPipeline own = ((TypeAccess) (Object) type).atw$pipeline();
        Way way = WAYS.get(own);
        if (way == null) WAYS.put(own, way = new Way());
        way.asked[kind] = true;
        return way.good[kind];
    }

    /** For the pipeline of a {@link RenderType}, and the texture of its main picture or null. */
    public interface TypeAccess { RenderPipeline atw$pipeline(); Object atw$picture(); }

    private static RenderPipeline copies(RenderPipeline of, int kind) {
        RenderPipeline.Builder b = RenderPipeline.builder().withLocation(Identifier.fromNamespaceAndPath("atw", SHADERS[kind] + of.getLocation().getNamespace() + "/" + of.getLocation().getPath()));
        //#if MC >= 260300
        Identifier vertex = of.getShaders().get(ShaderType.VERTEX), fragment = of.getShaders().get(ShaderType.FRAGMENT);
        List<ColorTargetState> colors = of.getColorTargetStates();
        b.withPushConstantSize(of.pushConstantSize());
        //#else
        Identifier vertex = of.getVertexShader(), fragment = of.getFragmentShader();
        List<ColorTargetState> colors = java.util.Arrays.asList(of.getColorTargetStates());
        //#endif
        b.withVertexShader(Identifier.fromNamespaceAndPath("atw", SHADERS[kind] + vertex.getNamespace() + "/" + vertex.getPath()));
        b.withFragmentShader(fragment);
        for (Map.Entry<String, String> value : of.getShaderDefines().values().entrySet()) ((DefineAccess) b).atw$define(value.getKey(), value.getValue());
        for (String flag : of.getShaderDefines().flags()) b.withShaderDefine(flag);
        for (BindGroupLayout layout : of.getBindGroupLayouts()) b.withBindGroupLayout(layout);
        if (kind == BODY) b.withBindGroupLayout(PLACES);
        for (int i = 0; i < colors.size(); i++) if (colors.get(i) == null) b.withUnusedColorTargetState(i); else b.withColorTargetState(i, colors.get(i));
        return b.withDepthStencilState(Optional.ofNullable(of.getDepthStencilState())).withPolygonMode(of.getPolygonMode()).withCull(of.isCull()).withPrimitiveTopology(of.getPrimitiveTopology())
                .withVertexBinding(0, of.getVertexFormatBinding(0)).withVertexBinding(1, kind == BODY ? NUMBER : RECORD).build();
    }

    /** For a value of a shader's define that is neither a whole number nor a fraction. */
    public interface DefineAccess { void atw$define(String key, String value); }

    // ---- The shader ----

    private static final String[] SHADERS = {"copies/", "bodies/"};
    /** Whether the game gives each attribute a number in the shader. Before 26.3 it finds them by name, and a number of ours would be wrong. */
    private static final boolean PLACED =
            //#if MC >= 260300
            true;
            //#else
            false;
            //#endif

    /** The source of one of our vertex shaders, made from the game's (or a resource pack's), or null when the name is not ours. */
    public static String shader(Identifier id, ShaderType type, Function<Identifier, String> game) {
        if (type != ShaderType.VERTEX || !id.getNamespace().equals("atw")) return null;
        int kind = id.getPath().startsWith(SHADERS[THING]) ? THING : id.getPath().startsWith(SHADERS[BODY]) ? BODY : -1;
        if (kind < 0) return null;
        if (NET.broken()) return null;
        try {
            String path = id.getPath().substring(SHADERS[kind].length()), own = game.apply(Identifier.fromNamespaceAndPath(path.substring(0, path.indexOf('/')), path.substring(path.indexOf('/') + 1)));
            return own == null ? null : kind == BODY ? CopyShader.bones(own, true, PLACED) : CopyShader.around(own, PLACED);
        } catch (RuntimeException | LinkageError error) { NET.stop(error); return null; }
    }

    // ---- Around the game's draws ----

    /** The game begins or goes on with a draw's corners. */
    public static void building(StagedVertexBuffer in, StagedVertexBuffer.Draw draw, VertexConsumer corners) {
        if (NET.broken()) return;
        buffer = in;
        building = draw;
        builder = corners;
    }

    /** Whether these corners are drawn in this frame and by the game. Lunar records what stands still once, in a buffer of its own, and plays that back: a copy would be missing in it for good. */
    private static boolean games(VertexConsumer corners) {
        if (corners != builder) return why("corners for " + corners.getClass().getName());
        return buffer == ((BufferAccess) Minecraft.getInstance().gameRenderer.featureRenderDispatcher()).atw$buffer() || why("somebody else's buffer");
    }

    /** For the buffer the game draws the world's things and bodies from. */
    public interface BufferAccess { StagedVertexBuffer atw$buffer(); }

    private static StagedVertexBuffer buffer;

    /** Before the game sends its corners, and before any drawing. */
    public static void send() {
        if (WAITING.isEmpty() || NET.broken()) return;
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
            ByteBuffer records = RUNS.write();
            GpuBuffer to = RECORDS.send(records, 0), blocks = null;
            ByteBuffer parts = BONES.write(Math.max(64, RenderSystem.getDevice().getDeviceInfo().limits().minUniformOffsetAlignment()));
            if (parts.hasRemaining()) {
                // A shader sees a whole block, also behind the last part.
                blocks = BLOCKS.send(parts, BLOCK);
                if (numbers == null) {
                    ByteBuffer all = ByteBuffer.allocateDirect(Bones.BLOCK * 4).order(java.nio.ByteOrder.nativeOrder());
                    for (int i = 0; i < Bones.BLOCK; i++) all.putInt(i * 4, i);
                    numbers = RenderSystem.getDevice().createBuffer(() -> "ATW copies, numbers", GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_COPY_DST, all);
                }
            }
            for (Ride ride : WAITING) { ride.records = to; ride.places = blocks; }
            RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS).getBuffer(SHELF.longest() / 4 * 6);
        } catch (RuntimeException | LinkageError error) { NET.stop(error); }
        WAITING.clear();
    }

    private static final int BLOCK = Bones.BLOCK * 64;

    /** Buffers for what is new in each frame, each used again when nobody draws from it any more. */
    private static final class Ring {
        private final String name;
        private final int usage;
        private final List<ArrayList<GpuBuffer>> free = new ArrayList<>();
        private int taken;
        Ring(String name, int usage) { this.name = name; this.usage = usage; for (int i = 0; i < RING; i++) free.add(new ArrayList<>()); }

        GpuBuffer send(ByteBuffer what, int more) {
            int size = what.remaining();
            GpuBuffer to = buffer(size + more);
            if (size > 0) RenderSystem.getDevice().createCommandEncoder().writeToBuffer(to.slice(0, size), what);
            return to;
        }

        private GpuBuffer buffer(int size) {
            ArrayList<GpuBuffer> mine = free.get(frame % RING);
            while (taken < mine.size()) {
                GpuBuffer old = mine.get(taken);
                if (old.size() >= size) { taken++; return old; }
                old.close();
                mine.remove(taken);
            }
            GpuBuffer made = RenderSystem.getDevice().createBuffer(() -> name, usage | GpuBuffer.USAGE_COPY_DST, Math.max(1 << 14, size * 2));
            mine.add(made);
            taken++;
            return made;
        }
    }

    /** The game is about to do this draw. */
    public static void next(StagedVertexBuffer.Draw draw, Object info) {
        next = null;
        nextInfo = null;
        if (NET.broken()) return;
        try { next = ((Carrier) draw).atw$ride(false); }
        catch (RuntimeException | LinkageError error) { NET.stop(error); }
        nextInfo = info;
    }

    /** The game's draw begins. When all it would draw are our faces without area, it gets our pipeline here and binds the rest for us: then the draw is ours, and not one more. */
    public static CompiledRenderPipeline pipeline(StagedVertexBuffer.ExecuteInfo info, RenderPass pass, RenderPipeline own, CompiledRenderPipeline theirs) {
        whole = false;
        if (NET.broken() || WAYS.isEmpty()) return theirs;
        try {
            Way way = WAYS.get(own);
            if (LOG) why("drawn: " + own.getLocation() + (way == null ? "" : way.good[THING] || way.good[BODY] ? " good" : " new"));
            if (way == null) return theirs;
            for (int kind = 0; kind < 2; kind++) if (way.asked[kind] && way.ours[kind] == null) {
                way.ours[kind] = copies(own, kind);
                way.good[kind] = compiled(way.ours[kind], pass) != null;
                if (!way.good[kind]) Atw.log("Copies: " + own.getLocation() + " stays with the game" + (kind == BODY ? " for bodies" : ""));
            }
            Ride ride = info == nextInfo ? next : null;
            if (ride == null || ride.records == null || info.indexCount() != ride.empty * 6 || !ride.runs.isEmpty() && !ride.bodies.isEmpty()) return theirs;
            CompiledRenderPipeline ours = compiled(way, ride.runs.isEmpty() ? BODY : THING, own, pass);
            whole = true;
            return ours;
        } catch (RuntimeException | LinkageError error) { NET.stop(error); return theirs; }
    }

    //#if MC < 260300
    /** The same where the game names the pipeline itself and not what was made of it. */
    public static RenderPipeline pipeline(StagedVertexBuffer.ExecuteInfo info, RenderPass pass, RenderPipeline own) {
        pipeline(info, pass, own, null);
        return whole ? WAYS.get(own).ours[next.runs.isEmpty() ? BODY : THING] : own;
    }
    //#endif

    private static boolean whole;

    private static CompiledRenderPipeline compiled(RenderPipeline ours, RenderPass pass) {
        //#if MC >= 260400
        return RenderSystem.getCompiledPipelineNullable(ours, pass.activeSubpass());
        //#elif MC >= 260300
        return RenderSystem.getCompiledPipelineNullable(ours);
        //#else
        CompiledRenderPipeline made = RenderSystem.getDevice().precompilePipeline(ours);
        return made.isValid() ? made : null;
        //#endif
    }

    private static CompiledRenderPipeline compiled(Way way, int kind, RenderPipeline own, RenderPass pass) {
        CompiledRenderPipeline ours = compiled(way.ours[kind], pass);
        if (ours == null) throw new IllegalStateException("no pipeline for " + own.getLocation());
        return ours;
    }

    /** Inside a draw of the game, everything is bound. True when it was ours alone; else the game draws, and {@link #after} follows. */
    public static boolean instead(RenderPass pass) {
        if (!whole) return false;
        whole = false;
        try { if (next.runs.isEmpty()) bodies(next, pass); else things(next, pass); }
        catch (RuntimeException | LinkageError error) { NET.stop(error); }
        finally { next = null; nextInfo = null; }
        return true;
    }

    /** Right after a draw the game had corners of its own for. */
    public static void after(PreparedRenderType type, Object info, RenderPass pass, RenderPipeline own) {
        Ride ride = !NET.broken() && info == nextInfo ? next : null;
        if (ride == null || ride.records == null) return;
        try {
            for (int kind = 0; kind < 2; kind++) {
                if (kind == THING ? ride.runs.isEmpty() : ride.bodies.isEmpty()) continue;
                //#if MC >= 260300
                pass.setPipeline(compiled(WAYS.get(own), kind, own, pass));
                //#else
                pass.setPipeline(WAYS.get(own).ours[kind]);
                //#endif
                RenderSystem.bindDefaultUniforms(pass);
                pass.setUniform("DynamicTransforms", type.dynamicTransforms());
                for (PreparedRenderType.Texture texture : type.textures())
                    //#if MC >= 260300
                    pass.setUniform(texture.name(), texture.textureView(), texture.sampler());
                    //#else
                    pass.bindTexture(texture.name(), texture.textureView(), texture.sampler());
                    //#endif
                if (kind == THING) things(ride, pass); else bodies(ride, pass);
            }
        } catch (RuntimeException | LinkageError error) { NET.stop(error); }
        finally { next = null; nextInfo = null; }
    }

    private static void order(RenderPass pass) {
        RenderSystem.AutoStorageIndexBuffer order = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
        pass.setIndexBuffer(order.getBuffer(SHELF.longest() / 4 * 6), order.type());
    }

    private static void things(Ride ride, RenderPass pass) {
        order(pass);
        pass.setVertexBuffer(1, ride.records.slice());
        Shelf.Store<VertexFormat> bound = null;
        for (Runs.Run run : ride.runs) {
            Shelf.Model<RenderType, VertexFormat> model = SHELF.model(run.model);
            if (model.store != bound) pass.setVertexBuffer(0, ((GpuBuffer) (bound = model.store).buffer).slice());
            pass.drawIndexed(model.corners / 4 * 6, run.count(), 0, model.first, run.first());
        }
        if (!reported) { reported = true; Atw.log("Copies: things in hands ride along"); }
    }

    private static void bodies(Ride ride, RenderPass pass) {
        order(pass);
        pass.setVertexBuffer(1, numbers.slice());
        Shelf.Store<VertexFormat> bound = null;
        for (Bones.Run run : ride.bodies) {
            Shelf.Model<RenderType, VertexFormat> model = SHELF.model(run.model);
            if (model.store != bound) pass.setVertexBuffer(0, ((GpuBuffer) (bound = model.store).buffer).slice());
            for (int from = 0; from < run.count(); from += run.most()) {
                pass.setUniform("AtwCopies", ride.places.slice(run.block(from), BLOCK));
                pass.drawIndexed(model.corners / 4 * 6, Math.min(run.most(), run.count() - from), 0, model.first, 0);
            }
        }
        if (!met) { met = true; Atw.log("Copies: bodies ride along"); }
    }

    private static boolean met;

    /** The frame is out. */
    public static void frame() {
        if (NET.broken()) {
            // Whatever we had is given back once, then nothing of ours is touched any more.
            if (closed) return;
            closed = true;
            try { tidy(); clear(); } catch (RuntimeException | LinkageError error) { Atw.log("Copies are off, and not all was given back: " + error); }
            return;
        }
        NET.run(Copies::tidy);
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
        RECORDS.taken = BLOCKS.taken = 0;
        written = builder = null;
        RUNS.clear();
        BONES.clear();
        WAITING.clear();
    }

    private static void clear() {
        for (Shelf.Store<VertexFormat> store : SHELF.stores()) if (store.buffer != null) ((GpuBuffer) store.buffer).close();
        SHELF.clear();
        OUTLINE_BOXES.clear();
        BODIES.clear();
    }

    /** Apart, so that Iris is only touched where it is. */
    private static final class Shaded {
        static boolean pack() { return net.irisshaders.iris.Iris.getPipelineManager().getPipelineNullable() instanceof net.irisshaders.iris.pipeline.IrisRenderingPipeline; }
    }
}
