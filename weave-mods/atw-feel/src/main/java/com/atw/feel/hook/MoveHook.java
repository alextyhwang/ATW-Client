package com.atw.feel.hook;

import net.weavemc.api.Hook;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Where LWJGL puts what the mouse did into its line, on each system. */
public final class MoveHook extends Hook {
    public MoveHook() { super("org/lwjgl/opengl/MacOSXNativeMouse", "org/lwjgl/opengl/LinuxMouse", "org/lwjgl/opengl/WindowsMouse"); }

    @Override public void transform(ClassNode node, AssemblerConfig config) {
        // Button, state, x, y, wheel, time.
        MethodNode put = Hooks.find(node, "putMouseEventWithCoords", "(BBIIIJ)V");
        if (put == null) return;
        LabelNode on = new LabelNode();
        InsnList ask = new InsnList();
        ask.add(new VarInsnNode(Opcodes.ILOAD, 1));
        ask.add(new VarInsnNode(Opcodes.ILOAD, 5));
        ask.add(Hooks.call("Moves", "needless", "(BI)Z"));
        ask.add(new JumpInsnNode(Opcodes.IFEQ, on));
        ask.add(new InsnNode(Opcodes.RETURN));
        ask.add(on);
        put.instructions.insert(ask);
        config.computeFrames();
    }
}
