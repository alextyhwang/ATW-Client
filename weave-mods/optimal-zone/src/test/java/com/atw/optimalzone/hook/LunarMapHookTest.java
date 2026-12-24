package com.atw.optimalzone.hook;

import static org.junit.jupiter.api.Assertions.*;

import com.atw.optimalzone.lunar.LunarNames;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

class LunarMapHookTest implements Opcodes {
    private static final String DRAW = "(Lcom/example/Event;FF)V", CORNER = "Lcom/example/Corner;";

    private static MethodNode method(ClassNode in, String name, String desc) {
        MethodNode m = new MethodNode(ACC_PUBLIC, name, desc, null, null);
        m.visitInsn(desc.endsWith("Z") ? ICONST_1 : NOP);
        m.visitInsn(desc.endsWith("Z") ? IRETURN : RETURN);
        in.methods.add(m);
        return m;
    }

    private static ClassNode map() {
        ClassNode node = new ClassNode();
        node.name = LunarNames.MAP;
        node.superName = "com/example/Hud";
        MethodNode make = new MethodNode(ACC_PUBLIC, "<init>", "()V", null, null);
        make.visitVarInsn(ALOAD, 0);
        make.visitInsn(ICONST_0);
        make.visitFieldInsn(GETSTATIC, "com/example/Corner", "TOP_RIGHT", CORNER);
        make.visitMethodInsn(INVOKESPECIAL, node.superName, "<init>", "(Z" + CORNER + ")V", false);
        make.visitInsn(RETURN);
        node.methods.add(make);
        method(node, LunarNames.DRAW, DRAW);
        method(node, LunarNames.CACHED, "()Z");
        return node;
    }

    private static List<String> calls(MethodNode m) {
        return java.util.stream.StreamSupport.stream(m.instructions.spliterator(), false).filter(i -> i instanceof MethodInsnNode).map(i -> ((MethodInsnNode) i).name).toList();
    }

    @Test void ourMapIsAskedFirstAndLunarsStaysBehindIt() {
        ClassNode node = map();
        assertTrue(LunarMapHook.map(node));
        for (MethodNode m : node.methods) switch (m.name) {
            case "<init>" -> {
                assertEquals(List.of("<init>", "made"), calls(m));
                assertEquals("TOP_LEFT", ((FieldInsnNode) m.instructions.get(2)).name);
                assertEquals(ICONST_1, m.instructions.get(1).getOpcode());
            }
            case "load" -> assertEquals(List.of("loading", "load"), calls(m));
            case LunarNames.DRAW -> assertEquals(List.of("draw"), calls(m));
            case LunarNames.PREVIEW -> assertEquals(List.of("draw", LunarNames.PREVIEW), calls(m));
            default -> assertEquals(List.of("live"), calls(m));
        }
        assertEquals(5, node.methods.size());
    }

    @Test void thePinnedLunarIsTheOneTheHookKnows() throws Exception {
        String jar = System.getProperty("atw.lunarJar", "");
        org.junit.jupiter.api.Assumptions.assumeFalse(jar.isEmpty(), "set ATW_LUNAR_JAR to check the pinned jar");
        try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(jar)) {
            for (String name : List.of(LunarNames.MAP, LunarNames.MAP_DATA)) {
                ClassNode node = new ClassNode();
                new org.objectweb.asm.ClassReader(zip.getInputStream(zip.getEntry(name + ".class")).readAllBytes()).accept(node, 0);
                assertTrue(name.equals(LunarNames.MAP) ? LunarMapHook.map(node) : LunarMapHook.data(node), name);
                for (MethodNode method : node.methods) {
                    method.maxStack += 8;
                    new org.objectweb.asm.tree.analysis.Analyzer<>(new org.objectweb.asm.tree.analysis.BasicVerifier()).analyze(node.name, method);
                }
            }
        }
    }

    @Test void anotherLunarStaysAsItIs() {
        ClassNode node = map();
        node.methods.removeIf(m -> m.name.equals(LunarNames.CACHED));
        assertFalse(LunarMapHook.map(node));
    }

    @Test void collectingChunksStopsWhileOursWorks() {
        ClassNode node = new ClassNode();
        node.name = LunarNames.MAP_DATA;
        String chunk = "(Lcom/example/Chunk;)V";
        method(node, LunarNames.CHUNK_CAME, chunk);
        method(node, LunarNames.CHUNK_LEFT, chunk);
        method(node, LunarNames.UPLOAD, "()V");
        method(node, LunarNames.MOVE, "(IIZ)V");
        method(node, LunarNames.RESIZE, "(II)V");
        method(node, "reset", "()V");
        MethodNode other = method(node, LunarNames.DRAW, "(Lcom/example/Pen;Lcom/example/Player;)V");
        assertTrue(LunarMapHook.data(node));
        for (MethodNode m : node.methods) assertEquals(m == other ? List.of() : List.of("live"), calls(m), m.name + m.desc);
    }
}
