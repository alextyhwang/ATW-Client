package com.atw.renderboost.hook;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.File;
import java.util.zip.ZipFile;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;

class PackedGroundHookTest implements Opcodes {
    private static ClassNode region(int sends, boolean moves) {
        ClassNode node = new ClassNode();
        node.name = PackedGroundHook.REGION;
        node.fields.add(new FieldNode(ACC_PUBLIC, "layer", PackedGroundHook.LAYER, null, null));
        MethodNode send = new MethodNode(ACC_PUBLIC, "bufferData", "(Ljava/nio/ByteBuffer;L" + PackedGroundHook.RANGE + ";)V", null, null);
        for (int i = 0; i < sends; i++) send.instructions.add(new MethodInsnNode(INVOKESTATIC, "net/minecraft/client/renderer/OpenGlHelper", "glBufferSubData", "(IJLjava/nio/ByteBuffer;)V", false));
        send.instructions.add(new InsnNode(RETURN));
        node.methods.add(send);
        for (String[] one : new String[][]{{"copyVboData", "(III)V"}, {"deleteGlBuffers", "()V"}}) {
            if (!moves && one[0].equals("copyVboData")) continue;
            MethodNode method = new MethodNode(ACC_PUBLIC, one[0], one[1], null, null);
            method.instructions.add(new InsnNode(RETURN));
            node.methods.add(method);
        }
        return node;
    }

    private static String ours(ClassNode node) {
        StringBuilder all = new StringBuilder();
        for (MethodNode method : node.methods) for (AbstractInsnNode insn : method.instructions) if (insn instanceof MethodInsnNode && ((MethodInsnNode) insn).owner.equals(PackedGroundHook.OURS)) all.append(((MethodInsnNode) insn).name).append(' ');
        return all.toString();
    }

    @Test void allThreePlacesTellUs() {
        ClassNode node = region(1, true);
        assertTrue(PackedGroundHook.change(node));
        assertEquals("sent moved dropped ", ours(node));
    }

    /** A second buffer that misses one of them would show wrong ground, so then there is none. */
    @Test void anotherOptiFineStaysAsItIs() {
        for (ClassNode node : new ClassNode[]{region(0, true), region(2, true), region(1, false)}) {
            assertFalse(PackedGroundHook.change(node));
            assertEquals("", ours(node));
        }
    }

    /** With a game's finished classes (Lunar's bake.cache). */
    @Test void theRealClassIsTheKnownOne() throws Exception {
        String file = System.getenv("ATW_BAKED_GAME");
        assumeTrue(file != null && new File(file).isFile(), "ATW_BAKED_GAME not set");
        try (ZipFile zip = new ZipFile(file)) {
            ClassNode node = new ClassNode();
            new ClassReader(zip.getInputStream(zip.getEntry(PackedGroundHook.REGION.replace('/', '.')))).accept(node, 0);
            assertTrue(PackedGroundHook.change(node));
            assertEquals("sent moved dropped ", ours(node));
            for (MethodNode method : node.methods) if (!method.instructions.toString().isEmpty()) new Analyzer<>(new BasicVerifier()).analyze(node.name, method);
        }
    }
}
