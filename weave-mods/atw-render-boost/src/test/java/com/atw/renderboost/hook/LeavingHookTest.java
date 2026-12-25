package com.atw.renderboost.hook;

import static org.junit.jupiter.api.Assertions.*;

import com.atw.renderboost.load.Leaving;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

class LeavingHookTest implements Opcodes {
    private static ClassNode type(String name, String method, AbstractInsnNode... body) {
        ClassNode node = new ClassNode();
        node.name = name;
        MethodNode code = new MethodNode(ACC_PUBLIC, method, "()V", null, null);
        for (AbstractInsnNode insn : body) code.instructions.add(insn);
        node.methods.add(code);
        return node;
    }

    private static MethodInsnNode call(String owner, String name, String desc) { return new MethodInsnNode(INVOKESTATIC, owner, name, desc, false); }

    @Test void theWaitForTheServerGetsAnEnd() {
        ClassNode node = type(LeavingHook.SERVER, "initiateShutdown", new InsnNode(ACONST_NULL), call("com/google/common/util/concurrent/Futures", "getUnchecked", "(Ljava/util/concurrent/Future;)Ljava/lang/Object;"), new InsnNode(POP), new InsnNode(RETURN));
        assertTrue(LeavingHook.change(node));
        InsnList code = node.methods.get(0).instructions;
        assertEquals(ALOAD, code.get(1).getOpcode());
        assertEquals("farewell", ((MethodInsnNode) code.get(2)).name);
        assertEquals(5, code.size());
        assertFalse(LeavingHook.change(node), "a second time there is nothing to change");
    }

    @Test void anEmptyListOfPlayersIsNoReasonNotToStart() {
        ClassNode node = type(LeavingHook.PLAYERS, "load", new InsnNode(ACONST_NULL), call("com/google/common/collect/Lists", "reverse", "(Ljava/util/List;)Ljava/util/List;"), new InsnNode(POP), new InsnNode(RETURN));
        assertTrue(LeavingHook.change(node));
        assertEquals("known", ((MethodInsnNode) node.methods.get(0).instructions.get(1)).name);
        assertTrue(Leaving.known(null).isEmpty());
        List<String> some = java.util.Collections.singletonList("a");
        assertSame(some, Leaving.known(some));
    }

    @Test void anotherGameStaysAsItIs() {
        ClassNode node = type(LeavingHook.SERVER, "initiateShutdown", new InsnNode(RETURN));
        assertFalse(LeavingHook.change(node));
        assertEquals(1, node.methods.get(0).instructions.size());
    }
}
