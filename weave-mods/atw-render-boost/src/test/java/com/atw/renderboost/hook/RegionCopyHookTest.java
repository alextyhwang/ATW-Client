package com.atw.renderboost.hook;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.atw.renderboost.terrain.RegionCopies;
import java.io.File;
import java.util.zip.ZipFile;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

class RegionCopyHookTest {
    private static ClassNode regions(int binds, int copies) {
        ClassNode node = new ClassNode();
        node.name = RegionCopyHook.REGION;
        MethodNode method = new MethodNode(Opcodes.ACC_PUBLIC, "copyVboData", "(III)V", null, null);
        for (int i = 0; i < binds; i++) method.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, RegionCopyHook.GL, "glBindBuffer", "(II)V", false));
        for (int i = 0; i < copies; i++) method.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, RegionCopyHook.GL, "glCopyBufferSubData", "(IIJJJ)V", false));
        node.methods.add(method);
        return node;
    }

    private static long ours(ClassNode node) {
        long count = 0;
        for (MethodNode method : node.methods) for (AbstractInsnNode insn : method.instructions)
            if (insn instanceof MethodInsnNode && ((MethodInsnNode) insn).owner.endsWith("RegionCopies")) count++;
        return count;
    }

    private static boolean marked(ClassNode node) { return node.fields.stream().anyMatch(f -> f.name.equals(RegionCopies.MARK)); }

    @Test void theKnownClassAsksUsAndSaysSo() {
        ClassNode node = regions(12, 2);
        assertTrue(RegionCopyHook.moves(node));
        assertEquals(14, ours(node));
        assertTrue(marked(node));
    }

    @Test void anotherOptiFineStaysAsItIs() {
        for (int[] other : new int[][]{{11, 2}, {12, 1}, {13, 2}, {0, 0}}) {
            ClassNode node = regions(other[0], other[1]);
            assertFalse(RegionCopyHook.moves(node));
            assertEquals(0, ours(node));
            assertFalse(marked(node));
        }
    }

    /** With a game's finished classes (Lunar's bake.cache). */
    @Test void theRealClassesAreTheKnownOnes() throws Exception {
        String file = System.getenv("ATW_BAKED_GAME");
        assumeTrue(file != null && new File(file).isFile(), "ATW_BAKED_GAME not set");
        try (ZipFile zip = new ZipFile(file)) {
            for (String name : new String[]{RegionCopyHook.GL, RegionCopyHook.REGION, RegionCopyHook.OPTION, MacFrameHook.WINDOW}) {
                ClassNode node = new ClassNode();
                new ClassReader(zip.getInputStream(zip.getEntry(name.replace('/', '.')))).accept(node, 0);
                assertTrue(name.equals(RegionCopyHook.GL) ? RegionCopyHook.asked(node) : name.equals(RegionCopyHook.REGION) ? RegionCopyHook.moves(node)
                        : name.equals(RegionCopyHook.OPTION) ? RegionCopyHook.option(node) : MacFrameHook.change(node), name);
            }
        }
    }
}
