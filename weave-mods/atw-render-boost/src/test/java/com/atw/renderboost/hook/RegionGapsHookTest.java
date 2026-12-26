package com.atw.renderboost.hook;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.File;
import java.util.zip.ZipFile;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

class RegionGapsHookTest {
    private static ClassNode region(String missing) {
        ClassNode node = new ClassNode();
        node.name = RegionGapsHook.REGION;
        for (String field : new String[]{"glBufferId", "capacity", "positionTop", "sizeUsed", "vertexBytes"}) if (!field.equals(missing)) node.fields.add(new FieldNode(Opcodes.ACC_PUBLIC, field, "I", null, null));
        node.fields.add(new FieldNode(Opcodes.ACC_PUBLIC, "rangeList", "Lnet/optifine/util/LinkedList;", null, null));
        node.fields.add(new FieldNode(Opcodes.ACC_PUBLIC, "compactRangeLast", "Lnet/optifine/render/VboRange;", null, null));
        for (String[] name : new String[][]{{"compactRanges", "(I)V"}, {"bufferData", "(Ljava/nio/ByteBuffer;Lnet/optifine/render/VboRange;)V"}}) {
            if (name[0].equals(missing)) continue;
            MethodNode method = new MethodNode(Opcodes.ACC_PUBLIC, name[0], name[1], null, null);
            method.instructions.add(new InsnNode(Opcodes.RETURN));
            node.methods.add(method);
        }
        return node;
    }

    private static int ours(ClassNode node) {
        int count = 0;
        for (MethodNode method : node.methods) for (AbstractInsnNode insn : method.instructions)
            if (insn instanceof MethodInsnNode && ((MethodInsnNode) insn).owner.endsWith("RegionGaps")) count++;
        return count;
    }

    @Test void theKnownClassAsksUsFirst() {
        ClassNode node = region("");
        assertTrue(RegionGapsHook.change(node));
        assertEquals(3, ours(node));
    }

    @Test void anotherOptiFineStaysAsItIs() {
        for (String missing : new String[]{"capacity", "bufferData", "compactRanges"}) {
            ClassNode node = region(missing);
            assertFalse(RegionGapsHook.change(node));
            assertEquals(0, ours(node));
        }
    }

    @Test void furtherRegionsNeedTheirLayerAndGoWithTheFirst() {
        ClassNode node = region("");
        assertTrue(RegionGapsHook.change(node));
        assertFalse(RegionGapsHook.chains(node));
        node.fields.add(new FieldNode(Opcodes.ACC_PUBLIC, "layer", "Lnet/minecraft/util/EnumWorldBlockLayer;", null, null));
        for (String[] name : new String[][]{{"<init>", "(Lnet/minecraft/util/EnumWorldBlockLayer;)V"}, {"deleteGlBuffers", "()V"}}) {
            assertFalse(RegionGapsHook.chains(node));
            MethodNode method = new MethodNode(Opcodes.ACC_PUBLIC, name[0], name[1], null, null);
            method.instructions.add(new InsnNode(Opcodes.RETURN));
            node.methods.add(method);
        }
        assertTrue(RegionGapsHook.chains(node));
        assertEquals(4, ours(node));
    }

    /** With a game's finished classes (Lunar's bake.cache). */
    @Test void theRealClassIsTheKnownOne() throws Exception {
        String file = System.getenv("ATW_BAKED_GAME");
        assumeTrue(file != null && new File(file).isFile(), "ATW_BAKED_GAME not set");
        try (ZipFile zip = new ZipFile(file)) {
            ClassNode node = new ClassNode();
            new ClassReader(zip.getInputStream(zip.getEntry(RegionGapsHook.REGION.replace('/', '.')))).accept(node, 0);
            assertTrue(RegionGapsHook.change(node));
            assertTrue(RegionGapsHook.chains(node));
            ClassNode buffer = new ClassNode();
            new ClassReader(zip.getInputStream(zip.getEntry(RegionGapsHook.BUFFER.replace('/', '.')))).accept(buffer, 0);
            assertTrue(RegionGapsHook.piece(buffer));
        }
    }
}
