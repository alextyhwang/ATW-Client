package com.atw.renderboost.hook;

import static org.junit.jupiter.api.Assertions.*;

import java.io.InputStream;
import java.nio.file.*;
import java.util.zip.ZipFile;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;

class ListHookTest {
    @Test void anotherListIsLeftAlone() {
        ClassNode node = new ClassNode();
        node.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, ListHook.LIST, null, "net/minecraft/client/gui/Gui", null);
        for (String name : new String[]{"renderPlayerlist", "drawPing", "drawScoreboardValues"}) {
            MethodVisitor code = node.visitMethod(Opcodes.ACC_PUBLIC, name, "()V", null, null);
            code.visitInsn(Opcodes.RETURN);
            code.visitMaxs(0, 1);
        }
        assertFalse(ListHook.change(node));
        for (MethodNode method : node.methods) for (AbstractInsnNode insn : method.instructions) assertFalse(insn instanceof MethodInsnNode);
    }

    /** Lunar's finished class, from a package's bake.cache. It may not be published, so without it this is left out. */
    @Test void lunarsRealListFits() throws Exception {
        String store = System.getenv("ATW_BAKED");
        Assumptions.assumeTrue(store != null && Files.isRegularFile(Paths.get(store)), "no ATW_BAKED");
        ClassNode node = new ClassNode();
        try (ZipFile zip = new ZipFile(store); InputStream in = zip.getInputStream(zip.getEntry(ListHook.LIST.replace('/', '.')))) { new ClassReader(in).accept(node, 0); }
        assertTrue(ListHook.change(node));
        int icons = 0;
        for (MethodNode method : node.methods) {
            StringBuilder calls = new StringBuilder();
            for (AbstractInsnNode insn : method.instructions) if (insn instanceof MethodInsnNode && ((MethodInsnNode) insn).owner.equals(ListHook.OURS)) calls.append(((MethodInsnNode) insn).name).append(' ');
            if (calls.length() == 0) continue;
            new Analyzer<BasicValue>(new BasicVerifier()).analyze(node.name, method);
            icons += calls.toString().split("icon ", -1).length - 1;
            if (method.name.endsWith("renderPlayerlist")) assertTrue(calls.toString().matches("begin (end )*(rect )+bind head head rect (end )+"), calls.toString());
            if (method.name.endsWith("onDrawString")) assertEquals("text ", calls.toString());
        }
        assertEquals(7, icons);
    }
}
