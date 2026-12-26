package com.atw.optimalzone.crowd;

import com.atw.fast.crowd.*;
import com.atw.optimalzone.OptimalZoneMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.*;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * The crowd for a shader pack, which draws everybody with programs of its own, once into its shadow map and once into the picture. Each person is worked out once a frame, in the
 * first of the two that sees them: {@link Boxes} and {@link Things} as always, and from these the graphics card makes finished corners ({@link CornerShader}) in one buffer that
 * both draw. {@link PackPiece} says which corners.
 */
final class Packed {
    /** Where somebody's corners lie. */
    static final class Place {
        private long frame;
        private int thing = -1, thingAt, hat = -1, hatAt;
        /** Runs of boxes: kind of run, first box, boxes. Then, once they are made, corners in their place. */
        private int[] runs = new int[12];
        private int many, shines, shineAt, shineStep;
        private final int[] thingShines = new int[GlThings.WAYS], hatShines = new int[GlThings.WAYS];
        private boolean made;
    }
    private static final int RED = 1, MIXED = 2;

    private static ContextCapabilities context;
    private static boolean able, reported, bumpy;
    private static Object looked;
    private static int box, item, cube, records, meshes, extras, revision, corners;
    private static int boxAtlas, boxWay, itemWay, itemTint;
    /** Counted in corners. */
    private static int capacity, end;
    private static long frame;
    private static boolean shadowed;

    private static final Boxes boxes = new Boxes(2048), shines = new Boxes(256);
    private static final Things things = GlThings.things;
    private static final ArrayList<Place> fresh = new ArrayList<>(), seen = new ArrayList<>();
    private static final ArrayList<EntityLivingBase> who = new ArrayList<>();
    private static final ArrayList<PackPiece> pool = new ArrayList<>();
    private static final List<PackPiece> pieces = new ArrayList<>();
    private static int used;
    /** Of what was made last: the first corner of each kind of thing, and of each way it shines. */
    private static int[] things0 = new int[32];
    private static int[][] shine0 = new int[GlThings.WAYS][32];

    private Packed() {}

    static boolean possible() {
        ContextCapabilities now = GLContext.getCapabilities();
        if (context != now) {
            context = now;
            able = now.OpenGL31 && (now.OpenGL33 || now.GL_ARB_instanced_arrays) && GL11.glGetInteger(GL20.GL_MAX_VERTEX_ATTRIBS) >= CornerShader.BOX.length;
            box = item = 0;
            capacity = 0;
            revision = -1;
        }
        return able && GlBoxes.able() && !bumpy();
    }

    /** A resource pack can bring armor with pictures of its height and gloss beside it. Those go by the texture, and here all lie in one. */
    private static boolean bumpy() {
        IResourceManager all = Minecraft.getMinecraft().getResourceManager();
        // The game makes new sprites when the packs change.
        Object now = Minecraft.getMinecraft().getTextureMapBlocks().getMissingSprite();
        if (looked == now) return bumpy;
        looked = now;
        bumpy = false;
        for (String of : new String[]{"leather", "chainmail", "iron", "gold", "diamond"}) for (int layer = 1; layer < 3; layer++) for (String kind : new String[]{"_n", "_s"}) {
            try { all.getResource(new ResourceLocation("textures/models/armor/" + of + "_layer_" + layer + kind + ".png")).getInputStream().close(); bumpy = true; }
            catch (java.io.IOException none) { /* As it should be. */ }
        }
        return bumpy;
    }

    /** Before the living things of a pass. */
    static void begin(boolean shadow) {
        // The shadow map comes first, but not in every frame.
        if (shadow || !shadowed) { frame++; end = 0; }
        shadowed = shadow;
        boxes.clear();
        shines.clear();
        fresh.clear();
        seen.clear();
        who.clear();
    }

    /** Whether this one is there already, as it was read last. */
    static boolean known(Place place) { return place.made && place.frame == frame; }
    /** Somebody is read anew. */
    static void forget(Place place) { place.frame = 0; }

    static void see(Place place, EntityLivingBase one) { seen.add(place); who.add(one); }

    static void start(Place place) {
        place.frame = frame;
        place.made = false;
        place.many = place.shines = 0;
        place.thing = place.hat = -1;
        place.shineAt = shines.count();
        fresh.add(place);
    }

    static void box(Place place, Shape shape, float[] m, int at, int slot, int texels, int color, int state, int turn, boolean red, boolean mixed) {
        int kind = (red ? RED : 0) | (mixed ? MIXED : 0), last = place.many * 3 - 3;
        if (last >= 0 && place.runs[last] == kind) place.runs[last + 2]++;
        else {
            if (last + 6 > place.runs.length) place.runs = java.util.Arrays.copyOf(place.runs, place.runs.length * 2);
            place.runs[last + 3] = kind;
            place.runs[last + 4] = boxes.count();
            place.runs[last + 5] = 1;
            place.many++;
        }
        boxes.add(shape, m, at, slot, texels, color, state, 0, turn, Boxes.NO_GROUND);
    }

    static void shine(Place place, Shape shape, float[] m, int at, int ticks, int texels, int color, int state, int turn) {
        shines.add(shape, m, at, ticks, texels, color, state, 0, turn, Boxes.NO_GROUND);
        place.shines++;
    }

    static void thing(Place place, boolean hat, int model, float[] m, int at, float[] grip, int state) {
        int number = things.many(model);
        things.add(model, m, at, grip, state);
        if (hat) { place.hat = model; place.hatAt = number; } else { place.thing = model; place.thingAt = number; }
    }

    /** After them: makes the corners of whoever is new, and says what this pass has to draw. */
    static List<PackPiece> end() {
        if (!fresh.isEmpty()) make();
        used = 0;
        pieces.clear();
        for (int i = 0; i < seen.size(); i++) {
            Place p = seen.get(i);
            EntityLivingBase one = who.get(i);
            for (int r = 0; r < p.many; r++) piece(PackPiece.BODY, GlBoxes.picture(), one, (p.runs[r * 3] & RED) != 0, (p.runs[r * 3] & MIXED) != 0).run(p.runs[r * 3 + 1], p.runs[r * 3 + 2]);
            if (p.thing >= 0) piece(PackPiece.THING, 0, one, false, true).run(p.thingAt, things.corners(p.thing));
            if (p.hat >= 0) piece(PackPiece.THING, 0, one, false, true).run(p.hatAt, things.corners(p.hat));
        }
        // Everything that shines comes after all that stands: only then is the depth the last one.
        for (int i = 0; !shadowed && i < seen.size(); i++) {
            Place p = seen.get(i);
            EntityLivingBase one = who.get(i);
            for (int way = 0; way < 2 && p.shines > 0; way++) piece(PackPiece.BODY_SHINE, 0, one, false, true).run(p.shineAt + way * p.shineStep, p.shines * Shape.CORNERS);
            shine(p.thing, p.thingShines, one);
            shine(p.hat, p.hatShines, one);
        }
        for (PackPiece piece : pieces) piece.end();
        return pieces;
    }

    private static void shine(int model, int[] at, EntityLivingBase one) {
        if (model < 0) return;
        for (int way = 0; way < GlThings.WAYS; way++) if ((things.ways(model) & 1 << way) != 0) piece(PackPiece.THING_SHINE, 0, one, false, true).run(at[way], things.corners(model));
    }

    static int buffer() { return corners; }

    private static PackPiece piece(int kind, int texture, EntityLivingBase one, boolean red, boolean mixed) {
        for (PackPiece piece : pieces) if (piece.is(kind, one.getClass(), red, mixed)) return piece;
        if (used == pool.size()) pool.add(new PackPiece());
        PackPiece piece = pool.get(used++);
        piece.start(kind, kind == PackPiece.BODY ? texture : Game.texture(kind == PackPiece.THING ? TextureMap.locationBlocksTexture : Game.SHINE), one, red, mixed);
        pieces.add(piece);
        return piece;
    }

    // ---- On the graphics card ----

    private static void make() {
        int bodies = end, moving = bodies + boxes.count() * Shape.CORNERS, step = shines.count() * Shape.CORNERS, next = moving + step * 2;
        if (things0.length < things.models()) {
            things0 = new int[things.models() * 2];
            shine0 = new int[GlThings.WAYS][things.models() * 2];
        }
        for (int way = -1; way < GlThings.WAYS; way++) for (int model = 0; model < things.models(); model++) {
            if (things.many(model) == 0 || way >= 0 && (things.ways(model) & 1 << way) == 0) continue;
            (way < 0 ? things0 : shine0[way])[model] = next;
            next += things.many(model) * things.corners(model);
        }
        for (Place p : fresh) {
            for (int r = 0; r < p.many; r++) { p.runs[r * 3 + 1] = bodies + p.runs[r * 3 + 1] * Shape.CORNERS; p.runs[r * 3 + 2] *= Shape.CORNERS; }
            p.shineAt = moving + p.shineAt * Shape.CORNERS;
            p.shineStep = step;
            if (p.thing >= 0) p.thingAt = place(p.thing, p.thingAt, p.thingShines);
            if (p.hat >= 0) p.hatAt = place(p.hat, p.hatAt, p.hatShines);
            p.made = true;
        }
        int before = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        if (box == 0) compile();
        room(next);
        GL11.glEnable(GL30.GL_RASTERIZER_DISCARD);
        try {
            if (boxes.count() > 0) {
                GL20.glUseProgram(box);
                GL20.glUniform2f(boxAtlas, GlBoxes.size(), GlBoxes.size());
                GL20.glUniform4f(boxWay, 0, 0, 0, 0);
                boxes(boxes, bodies);
            }
            for (int way = 0; way < 2 && step > 0; way++) {
                double turn = Math.toRadians(30 - way * 60);
                GL20.glUseProgram(box);
                GL20.glUniform2f(boxAtlas, GlBoxes.size(), GlBoxes.size());
                GL20.glUniform4f(boxWay, (float) Math.cos(turn), (float) Math.sin(turn), (0.001F + way * 0.003F) * 20, 1);
                boxes(shines, moving + way * step);
            }
            if (things.count() > 0) things();
        } finally {
            GL11.glDisable(GL30.GL_RASTERIZER_DISCARD);
            GL30.glBindBufferBase(GL30.GL_TRANSFORM_FEEDBACK_BUFFER, 0, 0);
            GL15.glBindBuffer(GL30.GL_TRANSFORM_FEEDBACK_BUFFER, 0);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
            GL20.glUseProgram(before);
        }
        end = next;
        if (!reported) { reported = true; OptimalZoneMod.log("[ATW Overlay] A crowd's corners for the shader pack come from the graphics card"); }
    }

    private static int place(int model, int number, int[] ways) {
        int far = number * things.corners(model);
        for (int way = 0; way < GlThings.WAYS; way++) ways[way] = shine0[way][model] + far;
        return things0[model] + far;
    }

    /** Room for so many corners. What the first pass made stays. */
    private static void room(int all) {
        if (all > capacity) {
            int larger = GL15.glGenBuffers();
            capacity = Math.max(all * 2, 1 << 16);
            GL15.glBindBuffer(GL31.GL_COPY_WRITE_BUFFER, larger);
            GL15.glBufferData(GL31.GL_COPY_WRITE_BUFFER, (long) capacity * CornerShader.STRIDE, GL15.GL_STREAM_COPY);
            if (end > 0) {
                GL15.glBindBuffer(GL31.GL_COPY_READ_BUFFER, corners);
                GL31.glCopyBufferSubData(GL31.GL_COPY_READ_BUFFER, GL31.GL_COPY_WRITE_BUFFER, 0, 0, (long) end * CornerShader.STRIDE);
                GL15.glBindBuffer(GL31.GL_COPY_READ_BUFFER, 0);
            }
            GL15.glBindBuffer(GL31.GL_COPY_WRITE_BUFFER, 0);
            if (corners != 0) GL15.glDeleteBuffers(corners);
            corners = larger;
        } else if (end == 0) {
            // The last frame may still be drawing from it: the driver gives another one.
            GL15.glBindBuffer(GL31.GL_COPY_WRITE_BUFFER, corners);
            GL15.glBufferData(GL31.GL_COPY_WRITE_BUFFER, (long) capacity * CornerShader.STRIDE, GL15.GL_STREAM_COPY);
            GL15.glBindBuffer(GL31.GL_COPY_WRITE_BUFFER, 0);
        }
    }

    private static void write(int to, int first, int many, int copies) {
        GL30.glBindBufferRange(GL30.GL_TRANSFORM_FEEDBACK_BUFFER, 0, corners, (long) to * CornerShader.STRIDE, (long) many * copies * CornerShader.STRIDE);
        GL30.glBeginTransformFeedback(GL11.GL_POINTS);
        GlBoxes.many(GL11.GL_POINTS, first, many, copies);
        GL30.glEndTransformFeedback();
    }

    private static void boxes(Boxes from, int to) {
        try {
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, cube);
            int[] sizes = {3, 4, 3, 2, 4, 4};
            for (int i = 0, at = 0; i < sizes.length; at += sizes[i++] * 4) still(i, sizes[i], GL11.GL_FLOAT, false, CornerShader.BOX_FLOATS * 4, at);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, records);
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, from.bytes(), GL15.GL_STREAM_DRAW);
            for (int i = 0; i < 3; i++) each(6 + i, 4, GL11.GL_FLOAT, false, Boxes.STRIDE, i * 16);
            each(9, 4, GL11.GL_UNSIGNED_SHORT, false, Boxes.STRIDE, 48);
            each(10, 4, GL11.GL_UNSIGNED_BYTE, false, Boxes.STRIDE, 56);
            each(11, 2, GL11.GL_UNSIGNED_SHORT, false, Boxes.STRIDE, 60);
            each(12, 4, GL11.GL_UNSIGNED_BYTE, true, Boxes.STRIDE, 64);
            each(13, 4, GL11.GL_UNSIGNED_BYTE, false, Boxes.STRIDE, 68);
            write(to, 0, Shape.CORNERS, from.count());
        } finally { off(CornerShader.BOX.length, CornerShader.BOX_STILL); }
    }

    private static void things() {
        if (revision != things.revision()) {
            revision = things.revision();
            ByteBuffer all = things.meshes();
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, meshes);
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, all, GL15.GL_STATIC_DRAW);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, extras);
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, CornerShader.extras(all), GL15.GL_STATIC_DRAW);
        }
        GL20.glUseProgram(item);
        try {
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, meshes);
            still(0, 3, GL11.GL_FLOAT, false, Things.CORNER, 0);
            still(1, 4, GL11.GL_UNSIGNED_BYTE, true, Things.CORNER, 12);
            still(2, 2, GL11.GL_FLOAT, false, Things.CORNER, 16);
            still(3, 3, GL11.GL_BYTE, true, Things.CORNER, 24);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, extras);
            still(4, 2, GL11.GL_FLOAT, false, CornerShader.EXTRA, 0);
            still(5, 4, GL11.GL_FLOAT, false, CornerShader.EXTRA, 8);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, records);
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, things.records(), GL15.GL_STREAM_DRAW);
            for (int way = -1; way < GlThings.WAYS; way++) {
                double turn = way < 0 ? 0 : Math.toRadians(GlThings.turn(way));
                boolean begun = false;
                for (int model = 0, from = 0; model < things.models(); model++) {
                    int many = things.many(model);
                    if (many == 0) continue;
                    if (way < 0 || (things.ways(model) & 1 << way) != 0) {
                        if (!begun) { begun = true; GL20.glUniform4f(itemWay, (float) Math.cos(turn), (float) Math.sin(turn), way < 0 ? 0 : GlThings.way(way), way < 0 ? 0 : 1); }
                        int color = things.shine(model);
                        if (way >= 0) GL20.glUniform4f(itemTint, (color & 255) / 255F, (color >> 8 & 255) / 255F, (color >> 16 & 255) / 255F, (color >>> 24) / 255F);
                        for (int i = 0; i < 3; i++) each(6 + i, 4, GL11.GL_FLOAT, false, Things.STRIDE, from + i * 16);
                        each(9, 4, GL11.GL_UNSIGNED_BYTE, false, Things.STRIDE, from + 48);
                        write((way < 0 ? things0 : shine0[way])[model], things.first(model), things.corners(model), many);
                    }
                    from += many * Things.STRIDE;
                }
            }
        } finally { off(CornerShader.THING.length, CornerShader.THING_STILL); }
    }

    private static void still(int index, int size, int type, boolean unit, int stride, long at) {
        GL20.glEnableVertexAttribArray(index);
        GL20.glVertexAttribPointer(index, size, type, unit, stride, at);
    }

    private static void each(int index, int size, int type, boolean unit, int stride, long at) {
        still(index, size, type, unit, stride, at);
        GlBoxes.step(index, 1);
    }

    private static void off(int all, int still) {
        for (int i = 0; i < all; i++) {
            GL20.glDisableVertexAttribArray(i);
            if (i >= still) GlBoxes.step(i, 0);
        }
    }

    private static void compile() {
        box = program(CornerShader.BODY, CornerShader.BOX);
        boxAtlas = GL20.glGetUniformLocation(box, "atlas");
        boxWay = GL20.glGetUniformLocation(box, "way");
        item = program(CornerShader.ITEM, CornerShader.THING);
        itemWay = GL20.glGetUniformLocation(item, "way");
        itemTint = GL20.glGetUniformLocation(item, "tint");
        float[] mesh = CornerShader.mesh();
        FloatBuffer all = BufferUtils.createFloatBuffer(mesh.length);
        all.put(mesh).flip();
        cube = GL15.glGenBuffers();
        records = GL15.glGenBuffers();
        meshes = GL15.glGenBuffers();
        extras = GL15.glGenBuffers();
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, cube);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, all, GL15.GL_STATIC_DRAW);
    }

    private static int program(String source, String[] attributes) {
        int shader = GL20.glCreateShader(GL20.GL_VERTEX_SHADER), program = GL20.glCreateProgram();
        GL20.glShaderSource(shader, source);
        GL20.glCompileShader(shader);
        if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) throw new IllegalStateException(GL20.glGetShaderInfoLog(shader, 900));
        GL20.glAttachShader(program, shader);
        for (int i = 0; i < attributes.length; i++) GL20.glBindAttribLocation(program, i, attributes[i]);
        GL30.glTransformFeedbackVaryings(program, CornerShader.OUT, GL30.GL_INTERLEAVED_ATTRIBS);
        GL20.glLinkProgram(program);
        GL20.glDeleteShader(shader);
        if (GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) throw new IllegalStateException(GL20.glGetProgramInfoLog(program, 900));
        return program;
    }
}
