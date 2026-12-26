package com.atw.optimalzone.crowd;

import com.atw.fast.crowd.*;
import com.atw.optimalzone.OptimalZoneMod;
import com.atw.optimalzone.render.RenderOptions;
import com.atw.optimalzone.render.StencilSetup;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.shader.Framebuffer;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.*;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;

/** Sends boxes to OpenGL and draws them, and keeps their textures in one large one. OpenGL 3.3, or 2.1 with the two extensions for instances (Apple). */
final class GlBoxes {
    private static final int DEPTH = GL14.GL_DEPTH_COMPONENT24;

    private static final class Program {
        final int id, round, fog, screen, flash, atlas, others, way, grown;
        Program(String vertex, String fragment) { this(vertex, fragment, BoxShader.ATTRIBUTES); }
        Program(String vertex, String fragment, String[] attributes) {
            id = Game.program(vertex, fragment, attributes);
            round = at("round"); fog = at("fog"); screen = at("screen"); flash = at("flash"); atlas = at("atlas"); others = at("others"); way = at("way"); grown = at("grown");
            GL20.glUseProgram(id);
            GL20.glUniform1i(at("skins"), 0);
            GL20.glUniform1i(at("lightmap"), 1);
            GL20.glUniform1i(at("world"), 3);
            for (int i = 0; i < KEPT.length; i++) GL20.glUniform1i(at(KEPT[i]), KEEP + i);
            GL20.glUseProgram(0);
        }
        private int at(String name) { return GL20.glGetUniformLocation(id, name); }
    }

    /** What {@link People} has for the graphics chip, each in a texture of its own: these names from this unit on. */
    private static final String[] KEPT = {"stills", "persons", "parts"};
    private static final int KEEP = 4;
    private static final int[] kept = new int[3], views = new int[3], lists = new int[3];
    private static int room;
    private static Program theirs, theirShine, theirShape;

    private static ContextCapabilities context;
    private static final Boxes NONE = new Boxes(1);
    private static boolean core, able;
    private static Program body, outline, shine, flat, early;
    private static int cube, copier;
    private static final java.util.IdentityHashMap<Boxes, int[]> STREAMS = new java.util.IdentityHashMap<>();
    private static int world, worldWidth, worldHeight;
    /** Whether the world's depth of this frame is there. */
    private static boolean depth;
    private static Atlas atlas;
    private static int picture;
    private static int crowded;
    private static long generation;

    private GlBoxes() {}

    static boolean possible() {
        depth = sent = false;
        ContextCapabilities now = GLContext.getCapabilities();
        if (context != now) {
            context = now;
            core = now.OpenGL33;
            able = (core || now.OpenGL20 && now.GL_ARB_draw_instanced && now.GL_ARB_instanced_arrays) && GL11.glGetInteger(GL20.GL_MAX_VERTEX_TEXTURE_IMAGE_UNITS) > 0
                    && GL11.glGetInteger(GL20.GL_MAX_VERTEX_ATTRIBS) >= BoxShader.ATTRIBUTES.length;
            body = outline = shine = flat = early = theirs = theirShine = theirShape = null;
            room = kept[0] = 0;
            STREAMS.clear();
            cube = copier = world = picture = 0;
            atlas = null;
        }
        return able && !Game.shaders() && GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM) == 0 && OpenGlHelper.isFramebufferEnabled();
    }

    /** Whether the graphics chip can work out how people stand. */
    static boolean people() {
        if (!RenderOptions.CROWD_PEOPLE || !Direct.people || !core || !able || failed) return false;
        if (theirs != null) return true;
        try {
            theirShape = new Program(BoxShader.people(BoxShader.EARLY_VERTEX), BoxShader.people(BoxShader.EARLY_FRAGMENT), BoxShader.PEOPLE_ATTRIBUTES);
            theirShine = new Program(BoxShader.people(BoxShader.SHINE_VERTEX), BoxShader.people(BoxShader.FRAGMENT), BoxShader.PEOPLE_ATTRIBUTES);
            GL20.glUseProgram(theirShine.id);
            GL20.glUniform1f(GL20.glGetUniformLocation(theirShine.id, "shining"), 1);
            GL20.glUseProgram(0);
            theirs = new Program(BoxShader.people(BoxShader.VERTEX), BoxShader.people(BoxShader.FRAGMENT), BoxShader.PEOPLE_ATTRIBUTES);
        } catch (IllegalStateException error) {
            failed = true;
            OptimalZoneMod.log("[ATW Overlay] A record for each box, because this driver does not take the shader for people: " + error.getMessage());
        }
        return !failed;
    }

    private static boolean failed;

    // ---- Textures ----

    /** True once after all places changed. Whoever holds places asks before and after getting one. */
    static boolean crowded() { boolean was = crowded > 0; crowded = 0; return was; }

    /** The place of a texture that is bound now, copied when it is new. Null when it cannot have one. */
    static Atlas.Slot slot(int texture) {
        if (atlas == null) atlas(2048);
        Atlas.Slot slot = atlas.find(texture);
        if (slot == null) {
            int width = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH), height = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
            if (texture == 0 || width < 1 || height < 1 || width > 1024 || height > 1024) return null;
            slot = atlas.add(texture, width, height);
            if (slot == null) {
                // Full: everybody gets a new place, in a larger one while that is possible.
                int size = Math.min(atlas.size * 2, Math.min(4096, GL11.glGetInteger(GL11.GL_MAX_TEXTURE_SIZE)));
                if (size > atlas.size) atlas(size); else atlas.clear();
                crowded++;
                slot = atlas.add(texture, width, height);
                if (slot == null) return null;
            }
        }
        if (slot.stale) copy(slot);
        return slot;
    }

    /** The game deletes a texture, and its number can come back for another one. */
    static void gone(int texture) { if (atlas != null) atlas.forget(texture); }

    /** It gets another picture under the same number: ours is old, and so is what we know of whoever wears it. */
    static void changed(int texture) {
        Atlas.Slot slot = atlas == null ? null : atlas.find(texture);
        if (slot == null) return;
        slot.stale = true;
        Bodies.restart();
    }

    private static void atlas(int size) {
        if (picture != 0) GL11.glDeleteTextures(picture);
        int before = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        picture = GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, picture);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, 0);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, size, size, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, before);
        atlas = new Atlas(size);
    }

    /** From texture to texture on the graphics chip. */
    private static void copy(Atlas.Slot slot) {
        int before = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D), target = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
        if (copier == 0) copier = OpenGlHelper.glGenFramebuffers();
        OpenGlHelper.glBindFramebuffer(OpenGlHelper.GL_FRAMEBUFFER, copier);
        try {
            OpenGlHelper.glFramebufferTexture2D(OpenGlHelper.GL_FRAMEBUFFER, OpenGlHelper.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, slot.texture, 0);
            if (OpenGlHelper.glCheckFramebufferStatus(OpenGlHelper.GL_FRAMEBUFFER) != OpenGlHelper.GL_FRAMEBUFFER_COMPLETE) throw new IllegalStateException("a skin cannot be copied");
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, picture);
            GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, slot.x, slot.y, 0, 0, slot.width, slot.height);
            slot.stale = false;
            generation++;
        } finally {
            OpenGlHelper.glFramebufferTexture2D(OpenGlHelper.GL_FRAMEBUFFER, OpenGlHelper.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, 0, 0);
            // Not always the game's own: a shader pack draws into others.
            OpenGlHelper.glBindFramebuffer(OpenGlHelper.GL_FRAMEBUFFER, target);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, before);
        }
    }

    // ---- Drawing ----

    static void bodies() {
        prepare();
        send();
        if (Bodies.through) world();
        // They are apart when our Metal library should have drawn them and then said no.
        if (Bodies.closed.count() > 0) bodies(Bodies.closed, Bodies.bodies.count() > 0 ? NONE : Bodies.shines);
        if (Bodies.bodies.count() > 0 || Bodies.people.open.count() > 0) bodies(Bodies.bodies, Bodies.shines);
    }

    /** The one large texture of all skins and armor, and how wide and high it is. */
    static int picture() { return picture; }
    static int size() { return atlas == null ? 1 : atlas.size; }

    private static void bodies(Boxes boxes, Boxes shining) {
        GlStateManager.enableDepth();
        GlStateManager.depthMask(true);
        GlStateManager.depthFunc(515);
        GlStateManager.enableBlend();
        GlStateManager.blendFunc(770, 771);
        GlStateManager.disableCull();
        int before = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, picture);
        try {
            use(body);
            GL20.glUniform2f(body.atlas, atlas.size, atlas.size);
            float[] f = Bodies.flash;
            GL20.glUniform4f(body.flash, f[0], f[1], f[2], f[3]);
            stream(boxes, true);
            boolean all = boxes == Bodies.bodies && Bodies.people.open.count() > 0;
            if (all) {
                use(theirs);
                GL20.glUniform2f(theirs.atlas, atlas.size, atlas.size);
                GL20.glUniform4f(theirs.flash, f[0], f[1], f[2], f[3]);
                people(Bodies.people.open, 0, false);
            }
            if (shining.count() > 0 || all && Bodies.people.shines.count() > 0) shine(shining, all);
        } finally {
            GL20.glUseProgram(0);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, before);
            GlStateManager.disableBlend();
            GlStateManager.enableCull();
        }
    }

    /** Two moving pictures, added to the armor. */
    private static void shine(Boxes shining, boolean all) {
        Minecraft.getMinecraft().getTextureManager().bindTexture(Game.SHINE);
        GlStateManager.depthFunc(514);
        GlStateManager.depthMask(false);
        GlStateManager.blendFunc(768, 1);
        try {
            for (int i = 0; i < 2; i++) {
                double turn = Math.toRadians(30 - i * 60);
                float[] f = Bodies.flash;
                for (Program p : new Program[]{shine, theirShine}) {
                    if (p == shine ? shining.count() == 0 : !all || Bodies.people.shines.count() == 0) continue;
                    use(p);
                    GL20.glUniform4f(p.flash, f[0], f[1], f[2], f[3]);
                    GL20.glUniform3f(p.way, (float) Math.cos(turn), (float) Math.sin(turn), (0.001F + i * 0.003F) * 20);
                    if (p == shine) stream(shining, true, i > 0); else people(Bodies.people.shines, 1, i > 0);
                }
            }
        } finally {
            GlStateManager.depthFunc(515);
            GlStateManager.depthMask(true);
            GlStateManager.blendFunc(770, 771);
        }
    }

    /** First the shapes at their size, then the larger ones where those did not go. Each pixel takes one color only. */
    static void outlines() {
        if (!able) return;
        prepare();
        if (Bodies.through && !depth) world();
        once(true);
        try {
            Program shapes = Bodies.walls == Bodies.FULL ? outline : flat;
            use(shapes);
            // Behind the world; whole bodies behind walls also show behind others.
            for (int go = 0; go < (shapes == flat ? 1 : 2); go++) {
                GL20.glUniform1f(shapes.others, go);
                GlStateManager.depthFunc(go == 0 ? 515 : 516);
                stream(Bodies.fills, false);
                stream(Bodies.edges, false);
            }
        } finally { once(false); }
    }

    /** Before the bodies: whatever of a living thing lies behind the world's surface. */
    static void shapes() {
        if (!able) return;
        prepare();
        send();
        once(true);
        try {
            GlStateManager.depthFunc(516);
            shapes(0);
            if (Bodies.gaps) {
                // They have no body, so in a gap of the wall the shape stands for it: whoever is behind stays behind.
                GlStateManager.depthFunc(515);
                GlStateManager.depthMask(true);
                shapes(1);
            }
        } finally { once(false); }
    }

    /** All shapes at their size, then all edges. */
    private static void shapes(int others) {
        People.Pairs all = Bodies.people.shape;
        for (int edge = 0; edge < 2; edge++) {
            Boxes boxes = edge == 0 ? Bodies.fills : Bodies.edges;
            if (boxes.count() > 0) {
                use(early);
                GL20.glUniform1f(early.others, others);
                stream(boxes, false, others > 0);
            }
            if (all.count() > 0) {
                use(theirShape);
                GL20.glUniform1f(theirShape.others, others);
                GL20.glUniform2f(theirShape.grown, edge == 0 ? 1 : Bodies.GROWN, edge);
                people(all, 2, edge + others > 0);
            }
        }
    }

    /** Everything about the people of this frame, once. */
    private static void send() {
        People all = Bodies.people;
        if (all.count() == 0 || sent) return;
        sent = true;
        if (kept[0] == 0) for (int i = 0; i < 3; i++) { kept[i] = GL15.glGenBuffers(); views[i] = GL11.glGenTextures(); lists[i] = GL15.glGenBuffers(); }
        int persons = all.count() * People.PERSON, parts = all.parts() * People.PART;
        if (records.capacity() < persons + parts) records = BufferUtils.createByteBuffer((persons + parts) * 2);
        records.clear();
        all.persons(records.asIntBuffer());
        records.position(persons);
        all.parts(records.slice().order(records.order()).asFloatBuffer());
        ByteBuffer changes = all.changes();
        boolean larger = room != all.size();
        if (larger || changes.hasRemaining()) {
            GL15.glBindBuffer(GL31.GL_TEXTURE_BUFFER, kept[0]);
            if (larger) {
                room = all.size();
                GL15.glBufferData(GL31.GL_TEXTURE_BUFFER, room, GL15.GL_DYNAMIC_DRAW);
                GL15.glBufferSubData(GL31.GL_TEXTURE_BUFFER, 0, all.all());
            } else GL15.glBufferSubData(GL31.GL_TEXTURE_BUFFER, all.from(), changes);
            all.sent();
        }
        records.limit(persons).position(0);
        GL15.glBindBuffer(GL31.GL_TEXTURE_BUFFER, kept[1]);
        GL15.glBufferData(GL31.GL_TEXTURE_BUFFER, records, GL15.GL_STREAM_DRAW);
        records.limit(persons + parts).position(persons);
        GL15.glBindBuffer(GL31.GL_TEXTURE_BUFFER, kept[2]);
        GL15.glBufferData(GL31.GL_TEXTURE_BUFFER, records, GL15.GL_STREAM_DRAW);
        GL15.glBindBuffer(GL31.GL_TEXTURE_BUFFER, 0);
    }

    private static boolean sent;
    private static ByteBuffer records = BufferUtils.createByteBuffer(1 << 14);

    /** One list of them: bodies 0, shine 1, shapes 2. again: the list is there already. */
    private static void people(People.Pairs pairs, int list, boolean again) {
        if (pairs.count() == 0) return;
        for (int i = 0; i < 3; i++) {
            GL13.glActiveTexture(GL13.GL_TEXTURE0 + KEEP + i);
            GL11.glBindTexture(GL31.GL_TEXTURE_BUFFER, views[i]);
            GL31.glTexBuffer(GL31.GL_TEXTURE_BUFFER, GL30.GL_RGBA32UI, kept[i]);
        }
        try {
            mesh();
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, lists[list]);
            if (!again) {
                records.clear();
                if (records.capacity() < pairs.count() * 4) records = BufferUtils.createByteBuffer(pairs.count() * 8);
                pairs.write(records.asIntBuffer());
                records.limit(pairs.count() * 4);
                GL15.glBufferData(GL15.GL_ARRAY_BUFFER, records, GL15.GL_STREAM_DRAW);
            }
            GL20.glEnableVertexAttribArray(4);
            GL30.glVertexAttribIPointer(4, 1, GL11.GL_UNSIGNED_INT, 4, 0);
            step(4, 1);
            many(GL11.GL_QUADS, 0, Shape.CORNERS, pairs.count());
        } finally {
            for (int i = 0; i < 5; i++) GL20.glDisableVertexAttribArray(i);
            step(4, 0);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
            for (int i = 2; i >= 0; i--) { GL13.glActiveTexture(GL13.GL_TEXTURE0 + KEEP + i); GL11.glBindTexture(GL31.GL_TEXTURE_BUFFER, 0); }
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
        }
    }

    /** The corners of a cube as the first four attributes. */
    private static void mesh() {
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, cube);
        int[] sizes = {3, 4, 3, 2};
        for (int i = 0, at = 0; i < 4; at += sizes[i++] * 4) { GL20.glEnableVertexAttribArray(i); GL20.glVertexAttribPointer(i, sizes[i], GL11.GL_FLOAT, false, Shape.CORNER, at); }
    }

    /** After the bodies: the invisible, in front of everything. */
    static void fronts() {
        if (!able) return;
        prepare();
        once(true);
        try {
            use(early);
            GL20.glUniform1f(early.others, 0);
            GlStateManager.depthFunc(519);
            stream(Bodies.frontFills, false);
            stream(Bodies.frontEdges, false);
        } finally { once(false); }
        if (Bodies.frontBodies.count() > 0) bodies(Bodies.frontBodies, Bodies.frontShines);
    }

    /** Each pixel takes one color only, by the stencil. On, and everything back. */
    private static void once(boolean begin) {
        boolean stencil = StencilSetup.ready();
        if (begin) {
            GlStateManager.enableDepth();
            GlStateManager.depthMask(false);
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
            GlStateManager.disableCull();
            GlStateManager.disableAlpha();
            if (!stencil) return;
            GL11.glEnable(GL11.GL_STENCIL_TEST);
            GL11.glStencilMask(0xFF);
            GL11.glClearStencil(0);
            GL11.glClear(GL11.GL_STENCIL_BUFFER_BIT);
            GL11.glStencilFunc(GL11.GL_EQUAL, 0, 0xFF);
            GL11.glStencilOp(GL11.GL_KEEP, GL11.GL_KEEP, GL11.GL_INCR);
        } else {
            GL20.glUseProgram(0);
            if (stencil) {
                GL11.glStencilFunc(GL11.GL_ALWAYS, 0, 0xFF);
                GL11.glStencilOp(GL11.GL_KEEP, GL11.GL_KEEP, GL11.GL_KEEP);
                GL11.glDisable(GL11.GL_STENCIL_TEST);
            }
            GlStateManager.depthFunc(515);
            GlStateManager.enableAlpha();
            GlStateManager.disableBlend();
            GlStateManager.depthMask(true);
            GlStateManager.enableCull();
        }
    }

    private static void prepare() {
        if (body != null) return;
        early = new Program(BoxShader.EARLY_VERTEX, BoxShader.EARLY_FRAGMENT);
        body = new Program(BoxShader.VERTEX, BoxShader.FRAGMENT);
        shine = new Program(BoxShader.SHINE_VERTEX, BoxShader.FRAGMENT);
        outline = new Program(BoxShader.OUTLINE_VERTEX, BoxShader.OUTLINE_FRAGMENT);
        flat = new Program(BoxShader.OUTLINE_VERTEX, BoxShader.FLAT_FRAGMENT);
        FloatBuffer mesh = BufferUtils.createFloatBuffer(Shape.mesh().length);
        mesh.put(Shape.mesh()).flip();
        cube = GL15.glGenBuffers();
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, cube);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, mesh, GL15.GL_STATIC_DRAW);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
    }

    private static void use(Program p) {
        GL20.glUseProgram(p.id);
        int mode = GL11.glIsEnabled(GL11.GL_FOG) ? GL11.glGetInteger(GL11.GL_FOG_MODE) : 0;
        GL20.glUniform1i(p.fog, mode);
        GL20.glUniform1f(p.round, mode != 0 && context.GL_NV_fog_distance && GL11.glGetInteger(34138) == 34139 ? 1 : 0);
        GL20.glUniform2f(p.screen, Math.max(1, worldWidth), Math.max(1, worldHeight));
    }

    private static void stream(Boxes boxes, boolean textured) { stream(boxes, textured, false); }

    /** Each list has a buffer of its own, so that a second pass needs no second copy. */
    private static void stream(Boxes boxes, boolean textured, boolean again) {
        if (boxes.count() == 0) return;
        int[] own = STREAMS.computeIfAbsent(boxes, none -> new int[]{GL15.glGenBuffers()});
        try {
            mesh();
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, own[0]);
            if (!again) GL15.glBufferData(GL15.GL_ARRAY_BUFFER, boxes.bytes(), GL15.GL_STREAM_DRAW);
            for (int i = 0; i < 3; i++) once(4 + i, 4, GL11.GL_FLOAT, false, i * 16);
            if (textured) {
                once(7, 4, GL11.GL_UNSIGNED_SHORT, false, 48);
                once(8, 4, GL11.GL_UNSIGNED_BYTE, false, 56);
                once(9, 2, GL11.GL_UNSIGNED_SHORT, false, 60);
                once(12, 4, GL11.GL_UNSIGNED_BYTE, true, 72);
            } else once(7, 3, GL11.GL_FLOAT, false, 48);
            once(10, 4, GL11.GL_UNSIGNED_BYTE, true, 64);
            once(11, 4, GL11.GL_UNSIGNED_BYTE, false, 68);
            once(13, 1, GL11.GL_FLOAT, false, 76);
            many(GL11.GL_QUADS, 0, Shape.CORNERS, boxes.count());
        } finally {
            for (int i = 0; i < BoxShader.ATTRIBUTES.length; i++) {
                GL20.glDisableVertexAttribArray(i);
                if (i >= BoxShader.STILL) step(i, 0);
            }
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
        }
    }

    private static void once(int index, int size, int type, boolean unit, int at) {
        GL20.glEnableVertexAttribArray(index);
        GL20.glVertexAttribPointer(index, size, type, unit, Boxes.STRIDE, at);
        step(index, 1);
    }

    static boolean able() { return able; }

    static void many(int mode, int first, int corners, int many) {
        if (core) GL31.glDrawArraysInstanced(mode, first, corners, many);
        else ARBDrawInstanced.glDrawArraysInstancedARB(mode, first, corners, many);
    }

    static void step(int index, int boxes) {
        if (core) GL33.glVertexAttribDivisor(index, boxes);
        else ARBInstancedArrays.glVertexAttribDivisorARB(index, boxes);
    }

    /** The world's depth as it is before the crowd: what lies in front of a body hides it. */
    private static void world() {
        depth = true;
        Framebuffer from = Minecraft.getMinecraft().getFramebuffer();
        int width = from.framebufferWidth, height = from.framebufferHeight;
        GL13.glActiveTexture(GL13.GL_TEXTURE3);
        try {
            if (world == 0) world = GL11.glGenTextures();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, world);
            if (width != worldWidth || height != worldHeight) {
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, GL11.GL_NONE);
                GL11.glCopyTexImage2D(GL11.GL_TEXTURE_2D, 0, DEPTH, 0, 0, width, height, 0);
                worldWidth = width;
                worldHeight = height;
            } else GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, width, height);
        } finally { GL13.glActiveTexture(GL13.GL_TEXTURE0); }
    }
}
