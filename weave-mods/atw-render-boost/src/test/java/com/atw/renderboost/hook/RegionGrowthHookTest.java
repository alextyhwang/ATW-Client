package com.atw.renderboost.hook;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.File;
import java.util.zip.ZipFile;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

class RegionGrowthHookTest implements Opcodes {
    private static ClassNode region(int access) {
        ClassNode node = new ClassNode();
        node.name = RegionGrowthHook.REGION;
        for (String name : new String[]{"glBufferId", "capacity", "vertexBytes", "positionTop"}) node.fields.add(new FieldNode(access, name, "I", null, null));
        node.fields.add(new FieldNode(access, "rangeList", "Lnet/optifine/util/LinkedList;", null, null));
        for (String name : new String[]{"bufferIndexVertex", "bufferCountVertex"}) node.fields.add(new FieldNode(access, name, "Ljava/nio/IntBuffer;", null, null));
        for (String[] one : new String[][]{{"expandVbo", "(I)V"}, {"bufferData", "(Ljava/nio/ByteBuffer;Lnet/optifine/render/VboRange;)V"}}) {
            MethodNode method = new MethodNode(ACC_PUBLIC, one[0], one[1], null, null);
            method.instructions.add(new InsnNode(RETURN));
            node.methods.add(method);
        }
        return node;
    }

    private static boolean asksUs(ClassNode node) {
        for (MethodNode method : node.methods) if (method.name.equals("expandVbo")) for (AbstractInsnNode insn : method.instructions) if (insn instanceof MethodInsnNode && ((MethodInsnNode) insn).name.equals("grow")) return true;
        return false;
    }

    @Test void theKnownClassAsksUs() {
        ClassNode node = region(ACC_PUBLIC);
        assertTrue(RegionGrowthHook.change(node));
        assertTrue(asksUs(node));
    }

    @Test void anotherOptiFineStaysAsItIs() {
        for (ClassNode node : new ClassNode[]{region(ACC_PRIVATE), region(ACC_PUBLIC | ACC_FINAL)}) {
            assertFalse(RegionGrowthHook.change(node));
            assertFalse(asksUs(node));
        }
    }

    /** With a game's finished classes (Lunar's bake.cache). */
    @Test void theRealClassIsTheKnownOne() throws Exception {
        String file = System.getenv("ATW_BAKED_GAME");
        assumeTrue(file != null && new File(file).isFile(), "ATW_BAKED_GAME not set");
        try (ZipFile zip = new ZipFile(file)) {
            ClassNode node = new ClassNode();
            new ClassReader(zip.getInputStream(zip.getEntry(RegionGrowthHook.REGION.replace('/', '.')))).accept(node, 0);
            assertTrue(RegionGrowthHook.change(node));
            assertTrue(asksUs(node));
        }
    }
}
