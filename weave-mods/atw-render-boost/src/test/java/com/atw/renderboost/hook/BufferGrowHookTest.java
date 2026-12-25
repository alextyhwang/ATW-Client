package com.atw.renderboost.hook;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.File;
import java.io.InputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.zip.ZipFile;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;

/** Minecraft's own WorldRenderer, with and without the change, filled corner by corner as water and lava do. */
class BufferGrowHookTest {
    private static final String NAME = "net.minecraft.client.renderer.WorldRenderer";
    /** 4 KB: 146 corners of blocks, 73 of a shader pack. */
    private static final int SMALL = 1024, LARGE = 4_000_000, CORNERS = 50_000;

    private static Class<?> builder(boolean changed) throws Exception {
        String jar = System.getProperty("atwboost.namePrepMappedJar", "");
        assumeTrue(!jar.isEmpty() && new File(jar).isFile(), "mapped client jar not present");
        ClassNode node = new ClassNode();
        try (ZipFile zip = new ZipFile(jar); InputStream in = zip.getInputStream(zip.getEntry(NAME.replace('.', '/') + ".class"))) { new ClassReader(in).accept(node, 0); }
        if (changed) assertTrue(BufferGrowHook.change(node));
        ClassWriter out = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        node.accept(out);
        byte[] bytes = out.toByteArray();
        return new ClassLoader(BufferGrowHookTest.class.getClassLoader()) {
            @Override protected Class<?> loadClass(String name, boolean link) throws ClassNotFoundException {
                // Its own small classes too: they may only be used from beside it.
                if (!name.equals(NAME) && !name.startsWith(NAME + "$")) return super.loadClass(name, link);
                Class<?> done = findLoadedClass(name);
                if (done != null) return done;
                byte[] own = bytes;
                if (!name.equals(NAME)) try (ZipFile zip = new ZipFile(jar); InputStream in = zip.getInputStream(zip.getEntry(name.replace('.', '/') + ".class"))) { own = new ClassReader(in).b; }
                catch (java.io.IOException error) { throw new ClassNotFoundException(name, error); }
                return defineClass(name, own, 0, own.length);
            }
        }.loadClass(NAME);
    }

    // Minecraft is there when the tests run, not when they are compiled.
    private static final String FORMATS = "net.minecraft.client.renderer.vertex.";

    private static Object blocks() throws Exception { return Class.forName(FORMATS + "DefaultVertexFormats").getField("BLOCK").get(null); }

    /** As long as the corners OptiFine makes for shader packs. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Object pack() throws Exception {
        Class<?> type = Class.forName(FORMATS + "VertexFormat"), element = Class.forName(FORMATS + "VertexFormatElement");
        Class number = Class.forName(FORMATS + "VertexFormatElement$EnumType"), use = Class.forName(FORMATS + "VertexFormatElement$EnumUsage");
        Object format = type.getConstructor().newInstance();
        Method add = java.util.Arrays.stream(type.getMethods()).filter(m -> java.util.Arrays.equals(m.getParameterTypes(), new Class<?>[]{element})).findFirst().get();
        for (Object one : (List<?>) type.getMethod("getElements").invoke(blocks())) add.invoke(format, one);
        add.invoke(format, element.getConstructor(int.class, number, use, int.class).newInstance(0, Enum.valueOf(number, "FLOAT"), Enum.valueOf(use, "PADDING"), 7));
        assertEquals(56, length(format, "getNextOffset"));
        return format;
    }

    private static int length(Object format, String how) throws Exception { return (int) format.getClass().getMethod(how).invoke(format); }

    /** ROUNDS buffers' worth of corners; the bytes of the last one. BLOCKS: every tenth quad comes at once, as those of blocks do. */
    private static byte[] fill(Class<?> type, Object format, int first, int corners, int rounds, boolean blocks) throws Exception {
        Object made = type.getConstructor(int.class).newInstance(first);
        Method begin = type.getMethod("begin", int.class, format.getClass()), pos = type.getMethod("pos", double.class, double.class, double.class), color = type.getMethod("color", int.class, int.class, int.class, int.class),
                tex = type.getMethod("tex", double.class, double.class), light = type.getMethod("lightmap", int.class, int.class), end = type.getMethod("endVertex"), done = type.getMethod("finishDrawing"),
                data = type.getMethod("addVertexData", int[].class);
        try {
            for (int round = 0; round < rounds; round++) {
                begin.invoke(made, 7, format);
                for (int i = 0; i < corners; ) {
                    if (blocks && i % 40 == 0) {
                        int[] quad = new int[length(format, "getIntegerSize") * 4];
                        for (int k = 0; k < quad.length; k++) quad[k] = i * 31 + k;
                        data.invoke(made, (Object) quad);
                        i += 4;
                        continue;
                    }
                    pos.invoke(made, (double) i, i + .25, i + .5);
                    color.invoke(made, i & 255, i >> 8 & 255, 7, 255);
                    tex.invoke(made, i / 64D, i / 32D);
                    light.invoke(made, i & 1023, 240);
                    end.invoke(made);
                    i++;
                }
                done.invoke(made);
            }
        } catch (InvocationTargetException error) { if (error.getCause() instanceof RuntimeException) throw (RuntimeException) error.getCause(); throw error; }
        assertEquals(corners, type.getMethod("getVertexCount").invoke(made));
        ByteBuffer bytes = (ByteBuffer) type.getMethod("getByteBuffer").invoke(made);
        assertEquals(corners * length(format, "getNextOffset"), bytes.limit());
        byte[] all = new byte[bytes.limit()];
        bytes.duplicate().get(all);
        return all;
    }

    @Test void withoutItTheBufferNeverGrows() throws Exception {
        Class<?> theirs = builder(false);
        for (Object format : new Object[]{blocks(), pack()}) assertThrows(IndexOutOfBoundsException.class, () -> fill(theirs, format, SMALL, 200, 1, false));
    }

    @Test void itGrowsAndKeepsEveryCorner() throws Exception {
        Class<?> ours = builder(true), theirs = builder(false);
        for (Object format : new Object[]{blocks(), pack()}) for (boolean blocks : new boolean[]{false, true})
            assertArrayEquals(fill(theirs, format, LARGE, CORNERS, 1, blocks), fill(ours, format, SMALL, CORNERS, 1, blocks), length(format, "getNextOffset") + " bytes, blocks between: " + blocks);
    }

    /** A buffer is used again and again: what is left of the last piece must not count. */
    @Test void usedAgainItHoldsTheSame() throws Exception {
        Class<?> ours = builder(true), theirs = builder(false);
        assertArrayEquals(fill(theirs, pack(), LARGE, 9_000, 1, true), fill(ours, pack(), SMALL, 9_000, 3, true));
    }

    @Test void theSizesLunarStartsWith() throws Exception {
        Class<?> ours = builder(true);
        // See-through at our size, solid at ours: more than fits, as a piece full of steps of water or lava has.
        assertEquals(CORNERS * 56, fill(ours, pack(), ChunkBufferHook.leanSize(262144), CORNERS, 1, false).length);
        assertEquals(CORNERS * 2 * 28, fill(ours, blocks(), ChunkBufferHook.leanSize(2097152), CORNERS * 2, 1, false).length);
    }

    @Test void anotherWorldRendererStaysAsItIs() {
        ClassNode node = new ClassNode();
        node.name = BufferGrowHook.BUILDER;
        assertFalse(BufferGrowHook.change(node));
        node.fields.add(new FieldNode(1, "rawIntBuffer", "Ljava/nio/IntBuffer;", null, null));
        assertFalse(BufferGrowHook.change(node));
    }
}
