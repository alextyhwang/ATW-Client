package com.atw.renderboost.ground;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import org.lwjgl.opengl.*;

/**
 * A region's pieces as triangles, whose corners come from one list of indices for all ground, and whose draws the graphics card reads by itself.
 *
 * Vulkan has no quads: Mesa's Zink sends each through a geometry shader that makes two triangles, corners 0 1 3 and 1 2 3. The list has the same two, so the
 * picture stays the same, without that shader.
 */
public final class GroundIndirect {
    /** Can change at any time. Off until the lobby has shown a gain. */
    public static boolean on = Boolean.getBoolean("atw.ground.triangles");
    private static final int COMMAND = 20, SECTIONS = 4, SECTION = 1 << 20;
    private static int commands, corners, quads, section, at;
    private static IntBuffer memory;
    private static final GLSync[] BUSY = new GLSync[SECTIONS];
    private static boolean failed;

    private GroundIndirect() {}

    private static Boolean possible;

    static boolean possible() {
        if (possible == null) possible = asked();
        return possible;
    }

    private static boolean asked() {
        ContextCapabilities can = GLContext.getCapabilities();
        String driver = GL11.glGetString(GL11.GL_VERSION);
        // Measured on Zink only. Other drivers have quads of their own.
        return can.OpenGL43 && can.OpenGL44 && driver != null && driver.contains("Mesa") && "zink".equals(System.getenv("GALLIUM_DRIVER"));
    }

    /** Room for this layer's draws and corners. False: draw quads. */
    static boolean begin(Ground.Group[] groups, int used) {
        if (!on || failed || used == 0 || !possible()) return false;
        try {
            int ranges = 0, top = 0;
            for (int i = 0; i < used; i++) {
                ranges += groups[i].n;
                for (int j = 0; j < groups[i].n; j++) top = Math.max(top, groups[i].first[j] + groups[i].count[j]);
            }
            if (ranges * COMMAND > SECTION) return false;
            if (memory == null) storage();
            if (top / 4 > quads) corners(top / 4);
            if (at + ranges * COMMAND > SECTION) next();
            GL15.glBindBuffer(GL40.GL_DRAW_INDIRECT_BUFFER, commands);
            GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, corners);
            return true;
        } catch (RuntimeException | LinkageError error) {
            failed = true;
            System.out.println("[ATW Render Boost] Ground as quads: " + error);
            end();
            return false;
        }
    }

    static void draw(Ground.Group group) {
        int from = section * SECTION + at, put = from >> 2;
        for (int i = 0; i < group.n; i++) {
            memory.put(put++, group.count[i] / 4 * 6);
            memory.put(put++, 1);
            memory.put(put++, group.first[i] / 4 * 6);
            memory.put(put++, 0);
            memory.put(put++, 0);
        }
        at += group.n * COMMAND;
        GL43.glMultiDrawElementsIndirect(GL11.GL_TRIANGLES, GL11.GL_UNSIGNED_INT, from, group.n, 0);
    }

    static void end() {
        GL15.glBindBuffer(GL40.GL_DRAW_INDIRECT_BUFFER, 0);
        GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, 0);
    }

    private static void storage() {
        commands = GL15.glGenBuffers();
        GL15.glBindBuffer(GL40.GL_DRAW_INDIRECT_BUFFER, commands);
        int how = GL30.GL_MAP_WRITE_BIT | GL44.GL_MAP_PERSISTENT_BIT | GL44.GL_MAP_COHERENT_BIT;
        GL44.glBufferStorage(GL40.GL_DRAW_INDIRECT_BUFFER, (long) SECTION * SECTIONS, how);
        ByteBuffer mapped = GL30.glMapBufferRange(GL40.GL_DRAW_INDIRECT_BUFFER, 0, (long) SECTION * SECTIONS, how, null);
        if (mapped == null) throw new IllegalStateException("no memory for draws");
        memory = mapped.order(ByteOrder.nativeOrder()).asIntBuffer();
    }

    /** The card may still read what was written four sections ago. */
    private static void next() {
        BUSY[section] = GL32.glFenceSync(GL32.GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
        section = (section + 1) % SECTIONS;
        at = 0;
        GLSync last = BUSY[section];
        if (last == null) return;
        BUSY[section] = null;
        GL32.glClientWaitSync(last, GL32.GL_SYNC_FLUSH_COMMANDS_BIT, 1_000_000_000L);
        GL32.glDeleteSync(last);
    }

    private static void corners(int most) {
        int now = Math.max(1 << 16, quads);
        while (now < most) now += now / 2;
        if (corners == 0) corners = GL15.glGenBuffers();
        GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, corners);
        GL15.glBufferData(GL15.GL_ELEMENT_ARRAY_BUFFER, now * 24L, GL15.GL_STATIC_DRAW);
        ByteBuffer mapped = GL30.glMapBufferRange(GL15.GL_ELEMENT_ARRAY_BUFFER, 0, now * 24L, GL30.GL_MAP_WRITE_BIT | GL30.GL_MAP_INVALIDATE_BUFFER_BIT, null);
        if (mapped == null) throw new IllegalStateException("no memory for corners");
        IntBuffer to = mapped.order(ByteOrder.nativeOrder()).asIntBuffer();
        for (int quad = 0; quad < now; quad++) {
            int corner = quad * 4;
            to.put(corner).put(corner + 1).put(corner + 3).put(corner + 1).put(corner + 2).put(corner + 3);

        }
        if (!GL15.glUnmapBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER)) throw new IllegalStateException("corners lost");
        quads = now;
    }
}
