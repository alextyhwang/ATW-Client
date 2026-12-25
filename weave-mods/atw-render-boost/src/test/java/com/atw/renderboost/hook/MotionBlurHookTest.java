package com.atw.renderboost.hook;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

class MotionBlurHookTest {
    private static ClassNode group(String draw, String delete) {
        ClassNode node = new ClassNode();
        node.name = MotionBlurHook.GROUP;
        for (String[] one : new String[][]{{draw, "(F)V"}, {delete, "()V"}}) {
            MethodNode method = new MethodNode(Opcodes.ACC_PUBLIC, one[0], one[1], null, null);
            method.instructions.add(new InsnNode(Opcodes.RETURN));
            node.methods.add(method);
        }
        return node;
    }

    @Test void asksFirstAndTellsWhenItGoes() {
        ClassNode node = group("loadShaderGroup", "deleteShaderGroup");
        assertTrue(MotionBlurHook.change(node));
        MethodNode draw = node.methods.get(0), delete = node.methods.get(1);
        assertEquals("draw", ((MethodInsnNode) draw.instructions.get(2)).name);
        // A no goes on with the game's own code.
        assertEquals(Opcodes.IFEQ, draw.instructions.get(3).getOpcode());
        assertEquals(Opcodes.RETURN, draw.instructions.get(4).getOpcode());
        assertEquals("forget", ((MethodInsnNode) delete.instructions.get(1)).name);
    }

    @Test void leavesAnotherClassAlone() {
        ClassNode node = group("loadShaderGroup", "somethingElse");
        assertFalse(MotionBlurHook.change(node));
        assertEquals(1, node.methods.get(0).instructions.size());
    }
}
