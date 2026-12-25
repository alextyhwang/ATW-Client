package com.atw.feel.hook;

import net.weavemc.api.Hook;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** The line in which LWJGL keeps what the mouse did, the same on each system. */
public final class MoveHook extends Hook {
    private static final String LINE = "org/lwjgl/opengl/EventQueue", BYTES = "Ljava/nio/ByteBuffer;";
    public MoveHook() { super(LINE); }

    @Override public void transform(ClassNode node, AssemblerConfig config) {
        MethodNode put = Hooks.find(node, "putEvent", "(" + BYTES + ")Z");
        if (put == null) return;
        LabelNode on = new LabelNode();
        InsnList ask = new InsnList();
        ask.add(new VarInsnNode(Opcodes.ALOAD, 0));
        ask.add(new FieldInsnNode(Opcodes.GETFIELD, LINE, "queue", BYTES));
        ask.add(new VarInsnNode(Opcodes.ALOAD, 1));
        ask.add(Hooks.call("Moves", "join", "(" + BYTES + BYTES + ")Z"));
        ask.add(new JumpInsnNode(Opcodes.IFEQ, on));
        ask.add(new InsnNode(Opcodes.ICONST_1));
        ask.add(new InsnNode(Opcodes.IRETURN));
        ask.add(on);
        put.instructions.insert(ask);
        config.computeFrames();
    }
}
