package com.atw.renderboost.hook;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

class FrameHookTest implements Opcodes {
    private static MethodNode loop(int shows) {
        MethodNode method = new MethodNode(ACC_PUBLIC, "runGameLoop", "()V", null, null);
        for (int i = 0; i < shows; i++) {
            method.instructions.add(new VarInsnNode(ALOAD, 0));
            method.instructions.add(new MethodInsnNode(INVOKEVIRTUAL, "net/minecraft/client/Minecraft", "updateDisplay", "()V", false));
        }
        method.instructions.add(new InsnNode(RETURN));
        return method;
    }

    private static String calls(MethodNode method) {
        StringBuilder all = new StringBuilder();
        for (AbstractInsnNode insn : method.instructions) if (insn instanceof MethodInsnNode) all.append(((MethodInsnNode) insn).name).append(' ');
        return all.toString();
    }

    @Test void theSpareTimeIsAroundTheOnePlaceWhereTheWindowIsShown() {
        MethodNode method = loop(1);
        assertTrue(FrameHook.waits(method));
        assertEquals("drawn updateDisplay shown ", calls(method));
    }

    @Test void nothingGivesTheProcessorAwayAtTheEndOfAFrame() {
        MethodNode method = loop(1);
        method.instructions.insertBefore(method.instructions.getLast(), new MethodInsnNode(INVOKESTATIC, "java/lang/Thread", "yield", "()V", false));
        method.instructions.insertBefore(method.instructions.getLast(), new IntInsnNode(SIPUSH, 144));
        method.instructions.insertBefore(method.instructions.getLast(), new MethodInsnNode(INVOKESTATIC, "org/lwjgl/opengl/Display", "sync", "(I)V", false));
        assertEquals(2, FrameHook.paces(method));
        assertEquals("updateDisplay shown sync ", calls(method));
        for (AbstractInsnNode insn : method.instructions) if (insn instanceof MethodInsnNode && insn.getOpcode() == INVOKESTATIC) assertEquals("com/atw/renderboost/Pace", ((MethodInsnNode) insn).owner);
    }

    @Test void anotherLoopStaysAsItIs() {
        for (int shows : new int[]{0, 2}) {
            MethodNode method = loop(shows);
            assertFalse(FrameHook.waits(method));
            assertFalse(calls(method).contains("drawn"));
        }
    }
}
