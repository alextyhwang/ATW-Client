package com.atw.rebrand.hook;

import static org.junit.jupiter.api.Assertions.*;

import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** LWJGL's own classes for the Mac with our changes in them, run without a Mac: only Java's side of the window and the mouse. */
class RetinaHookTest {
    private static ClassNode read(String name) throws Exception {
        try (InputStream in = RetinaHookTest.class.getClassLoader().getResourceAsStream(name + ".class")) {
            assertNotNull(in, name);
            ClassNode node = new ClassNode();
            new ClassReader(in).accept(node, 0);
            return node;
        }
    }

    /** Loads a changed class of LWJGL, and beside it a Retina that says two pixels per point. */
    private static final class Changed extends ClassLoader {
        Changed() { super(RetinaHookTest.class.getClassLoader()); }

        @Override protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            boolean ours = name.equals("com.atw.rebrand.render.Retina");
            if (!ours && !name.startsWith("org.lwjgl.")) return super.loadClass(name, resolve);
            synchronized (this) {
                Class<?> known = findLoadedClass(name);
                if (known != null) return known;
                try {
                    ClassNode node = read(name.replace('.', '/'));
                    if (ours) two(node);
                    else if (node.name.contains("MacOSX")) RetinaHook.change(node);
                    ClassWriter out = new ClassWriter(ClassWriter.COMPUTE_MAXS);
                    node.accept(out);
                    byte[] made = out.toByteArray();
                    return defineClass(name, made, 0, made.length);
                } catch (Exception error) { throw new ClassNotFoundException(name, error); }
            }
        }

        private static void two(ClassNode node) {
            for (MethodNode method : node.methods) if (method.name.equals("windowed")) {
                method.instructions.clear();
                method.instructions.add(new InsnNode(Opcodes.FCONST_2));
                method.instructions.add(new InsnNode(Opcodes.FRETURN));
            }
        }
    }

    private static int count(MethodNode method, String name) {
        int count = 0;
        for (AbstractInsnNode insn : method.instructions) if (insn instanceof MethodInsnNode call && call.owner.equals(RetinaHook.RETINA) && call.name.equals(name)) count++;
        return count;
    }

    private static MethodNode method(ClassNode node, String name) { return node.methods.stream().filter(m -> m.name.equals(name)).findFirst().orElseThrow(); }

    /** If a new LWJGL calls something differently, this says so instead of the player's window. */
    @Test void everyPlaceInLwjglIsFound() throws Exception {
        for (String name : new String[]{RetinaHook.WINDOW, RetinaHook.TEST_WINDOW}) {
            ClassNode window = read(name);
            RetinaHook.change(window);
            assertEquals(1, count(method(window, "createWindow"), "window"), name);
            assertEquals(2, count(method(window, "createWindow"), "place"), name);
            assertTrue(count(method(window, "createWindow"), "opened") > 0, name);
            assertEquals(1, count(method(window, "getPixelScaleFactor"), "scale"), name);
            for (String size : new String[]{"getWidth", "getHeight"}) assertEquals(1, count(method(window, size), "pixels"), name);
            assertTrue(count(method(window, "wasResized"), "resized") > 0, name);
        }
        ClassNode mac = read(RetinaHook.WINDOW);
        RetinaHook.change(mac);
        assertEquals(1, count(method(mac, "setScaleFactor"), "screen"));
        assertTrue(count(method(mac, "getAvailableDisplayModes"), "modes") > 0);
        ClassNode lines = read(RetinaHook.LINES);
        RetinaHook.change(lines);
        assertEquals(1, count(method(lines, "glLineWidth"), "line"));
    }

    @Test void theMouseIsInPixelsAndLookingAroundIsNot() throws Exception {
        Class<?> type = new Changed().loadClass("org.lwjgl.opengl.MacOSXNativeMouse");
        Constructor<?> make = type.getDeclaredConstructors()[0];
        make.setAccessible(true);
        Object mouse = make.newInstance(null, null);
        Method moved = type.getMethod("mouseMoved", float.class, float.class, float.class, float.class, float.class, long.class);
        Method poll = type.getMethod("poll", IntBuffer.class, ByteBuffer.class);
        moved.setAccessible(true);
        poll.setAccessible(true);
        IntBuffer at = IntBuffer.allocate(3);
        ByteBuffer buttons = ByteBuffer.allocate(3);

        moved.invoke(mouse, 100.5f, 40f, 3f, 2f, 0f, 1L);
        poll.invoke(mouse, at, buttons);
        assertEquals(201, at.get(0));
        assertEquals(80, at.get(1));

        // Caught, as while playing. The native part of catching it is not needed here.
        Field grabbed = type.getDeclaredField("grabbed");
        grabbed.setAccessible(true);
        grabbed.set(mouse, true);
        moved.invoke(mouse, 0f, 0f, 7f, -5f, 0f, 2L);
        poll.invoke(mouse, at, buttons);
        assertEquals(7, at.get(0));
        assertEquals(5, at.get(1));
    }

    @Test void lunarsOwnScaleIsFound() throws Exception {
        String jar = System.getProperty("atw.lunarJar", "");
        org.junit.jupiter.api.Assumptions.assumeTrue(!jar.isEmpty() && new java.io.File(jar).isFile(), "ATW_LUNAR_JAR not set");
        try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(jar)) {
            for (String name : new String[]{RetinaHook.LUNAR_SCALED, LunarNames.GRAPHICS, RetinaHook.LUNAR_CROSSHAIR}) {
                java.util.zip.ZipEntry entry = zip.getEntry(name + ".class");
                assertNotNull(entry, "Lunar's names changed");
                ClassNode node = new ClassNode();
                new ClassReader(zip.getInputStream(entry)).accept(node, 0);
                assertTrue(RetinaHook.lunars(node), name);
            }
        }
    }

    @Test void otherSystemsAreLeftAlone() throws Exception {
        if (com.atw.rebrand.render.Retina.on()) return;
        ClassNode window = read(RetinaHook.WINDOW);
        new RetinaHook().transform(window, null);
        assertEquals(0, count(method(window, "createWindow"), "window"));
    }
}
