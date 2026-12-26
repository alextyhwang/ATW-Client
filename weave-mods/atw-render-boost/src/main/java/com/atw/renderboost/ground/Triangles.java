package com.atw.renderboost.ground;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import org.lwjgl.opengl.*;

/**
 * The ground under a shader pack as triangles, whose corners come from one list of indices for all, and whose draws the graphics card reads by itself.
 *
 * Vulkan has no quads: Mesa's Zink sends each through a geometry shader that makes two triangles, corners 0 1 3 and 1 2 3. The list has the same two, so the
 * picture stays the same, without that shader. A pack hands many values from corner to pixel, and all of them went through it. Without a pack this brings nothing:
 * there the processor is what the picture waits for.
 */
final class Triangles {
    /** Can change at any time. */
    public static boolean on = !"false".equals(System.getProperty("atw.pack.triangles"));
    private static final int COMMAND = 20, SECTIONS = 4, SECTION = 1 << 20;
    private static int commands, corners, quads, section, at;
    private static IntBuffer memory;
    private static final GLSync[] BUSY = new GLSync[SECTIONS];
    private static boolean failed;
    private static Boolean possible;
    private static MethodHandle program, times;

    private Triangles() {}

    private static boolean asked() {
        ContextCapabilities can = GLContext.getCapabilities();
        String driver = GL11.glGetString(GL11.GL_VERSION);
        // Other drivers have quads of their own.
        if (!can.OpenGL43 || !can.OpenGL44 || driver == null || !driver.contains("Mesa") || !"zink".equals(System.getenv("GALLIUM_DRIVER"))) return false;
        try {
            Class<?> one = Class.forName("net.optifine.shaders.Program");
            program = MethodHandles.publicLookup().findStaticGetter(Class.forName("net.optifine.shaders.Shaders"), "activeProgram", one).asType(MethodType.methodType(Object.class));
            times = MethodHandles.publicLookup().unreflect(one.getMethod("getCountInstances")).asType(MethodType.methodType(int.class, Object.class));
            return true;
        } catch (ReflectiveOperationException | LinkageError other) { return false; }
    }

    /** Pieces of the buffer that is bound, as OptiFine's own call takes them. False: draw quads. Each begins at a multiple of four corners. */
    static boolean draw(IntBuffer first, IntBuffer count) {
        if (!on || failed) return false;
        if (possible == null) possible = asked();
        int n = first.remaining();
        if (!possible || n == 0 || n * COMMAND > SECTION) return false;
        try {
            // Some packs want everything several times.
            if ((int) times.invokeExact((Object) program.invokeExact()) > 1) return false;
            int top = 0;
            for (int i = 0, a = first.position(), b = count.position(); i < n; i++) {
                int from = first.get(a + i);
                if ((from & 3) != 0) return false;
                top = Math.max(top, from + count.get(b + i));
            }
            if (memory == null) storage();
            if (top / 4 > quads) corners(top / 4);
            if (at + n * COMMAND > SECTION) next();
            int from = section * SECTION + at, put = from >> 2;
            for (int i = 0, a = first.position(), b = count.position(); i < n; i++) {
                memory.put(put++, count.get(b + i) / 4 * 6);
                memory.put(put++, 1);
                memory.put(put++, first.get(a + i) / 4 * 6);
                memory.put(put++, 0);
                memory.put(put++, 0);
            }
            at += n * COMMAND;
            GL15.glBindBuffer(GL40.GL_DRAW_INDIRECT_BUFFER, commands);
            GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, corners);
            GL43.glMultiDrawElementsIndirect(GL11.GL_TRIANGLES, GL11.GL_UNSIGNED_INT, from, n, 0);
            return true;
        } catch (Throwable error) {
            failed = true;
            System.out.println("[ATW Render Boost] Shader packs draw quads: " + error);
            return false;
        } finally {
            GL15.glBindBuffer(GL40.GL_DRAW_INDIRECT_BUFFER, 0);
            GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, 0);
        }
    }

    private static void storage() {
        commands = GL15.glGenBuffers();
        GL15.glBindBuffer(GL40.GL_DRAW_INDIRECT_BUFFER, commands);
        int how = GL30.GL_MAP_WRITE_BIT | GL44.GL_MAP_PERSISTENT_BIT | GL44.GL_MAP_COHERENT_BIT;
        GL44.glBufferStorage(GL40.GL_DRAW_INDIRECT_BUFFER, (long) SECTION * SECTIONS, how);
        ByteBuffer mapped = GL30.glMapBufferRange(GL40.GL_DRAW_INDIRECT_BUFFER, 0, (long) SECTION * SECTIONS, how, null);
        if (mapped == null) throw new IllegalStateException("no memory for draws");
        memory = mapped.order(ByteOrder.nativeOrder()).asIntBuffer();
        System.out.println("[ATW Render Boost] Shader packs draw triangles");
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
