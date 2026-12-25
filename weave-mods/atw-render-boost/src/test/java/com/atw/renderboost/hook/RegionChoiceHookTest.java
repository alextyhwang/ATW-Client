package com.atw.renderboost.hook;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.File;
import java.util.zip.ZipFile;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

class RegionChoiceHookTest {
    private static ClassNode with(String name, String desc, int end) {
        ClassNode node = new ClassNode();
        MethodNode method = new MethodNode(Opcodes.ACC_PUBLIC, name, desc, null, null);
        if (end == Opcodes.IRETURN) method.instructions.add(new InsnNode(Opcodes.ICONST_1));
        method.instructions.add(new InsnNode(end));
        node.methods.add(method);
        return node;
    }

    private static MethodInsnNode call(ClassNode node) {
        for (AbstractInsnNode insn : node.methods.get(0).instructions) if (insn instanceof MethodInsnNode) return (MethodInsnNode) insn;
        return null;
    }

    @Test void theOptionGoesThroughUs() {
        ClassNode node = with("isRenderRegions", "()Z", Opcodes.IRETURN);
        assertTrue(RegionChoiceHook.option(node));
        assertEquals("regions", call(node).name);
        assertEquals(Opcodes.IRETURN, call(node).getNext().getOpcode());
    }

    @Test void weHearWhenAllPiecesAreMadeAnew() {
        ClassNode node = with("createRenderChunks", "(Lnet/minecraft/client/renderer/chunk/IRenderChunkFactory;)V", Opcodes.RETURN);
        assertTrue(RegionChoiceHook.pieces(node));
        assertSame(call(node), node.methods.get(0).instructions.getFirst());
    }

    @Test void anotherOptiFineStaysAsItIs() {
        ClassNode node = with("somethingElse", "()Z", Opcodes.IRETURN);
        assertFalse(RegionChoiceHook.option(node));
        assertFalse(RegionChoiceHook.pieces(node));
        assertNull(call(node));
    }

    /** With a game's finished classes (Lunar's bake.cache). */
    @Test void theRealClassesAreTheKnownOnes() throws Exception {
        String file = System.getenv("ATW_BAKED_GAME");
        assumeTrue(file != null && new File(file).isFile(), "ATW_BAKED_GAME not set");
        try (ZipFile zip = new ZipFile(file)) {
            for (String name : new String[]{RegionChoiceHook.OPTION, RegionChoiceHook.PIECES}) {
                ClassNode node = new ClassNode();
                new ClassReader(zip.getInputStream(zip.getEntry(name.replace('/', '.')))).accept(node, 0);
                assertTrue(name.equals(RegionChoiceHook.OPTION) ? RegionChoiceHook.option(node) : RegionChoiceHook.pieces(node), name);
            }
        }
    }
}
