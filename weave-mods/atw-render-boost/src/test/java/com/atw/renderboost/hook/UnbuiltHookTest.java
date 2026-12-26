package com.atw.renderboost.hook;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

class UnbuiltHookTest implements Opcodes {
    private static ClassNode upload(String takes) {
        ClassNode node = new ClassNode();
        node.name = UnbuiltHook.UPLOAD;
        MethodNode method = new MethodNode(ACC_PUBLIC, "draw", "(L" + takes + ";)V", null, null);
        method.instructions.add(new InsnNode(NOP));
        method.instructions.add(new InsnNode(RETURN));
        node.methods.add(method);
        return node;
    }

    @Test void isAskedBeforeAnythingIsSent() {
        ClassNode node = upload(UnbuiltHook.MESH);
        assertTrue(UnbuiltHook.change(node));
        InsnList all = node.methods.get(0).instructions;
        assertEquals("keep", ((MethodInsnNode) all.get(1)).name);
        assertEquals(IFEQ, all.get(2).getOpcode());
        assertEquals(RETURN, all.get(3).getOpcode());
        assertEquals(NOP, all.get(5).getOpcode());
    }

    @Test void anotherUploadStaysAsItIs() {
        ClassNode node = upload("java/lang/Object");
        assertFalse(UnbuiltHook.change(node));
        assertEquals(2, node.methods.get(0).instructions.size());
    }
}
