package com.atw.measure;

import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Clocks around the two calls LWJGL makes to the system at the end of a frame. */
public final class SwapHook extends Hook {
    public SwapHook() { super("org/lwjgl/opengl/MacOSXContextImplementation", "org/lwjgl/opengl/LinuxContextImplementation", "org/lwjgl/opengl/WindowsContextImplementation"); }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        for (MethodNode method : node.methods) {
            String name = method.name.equals("swapBuffers") && method.desc.equals("()V") ? "swap" : method.name.equals("update") && method.desc.equals("(Ljava/nio/ByteBuffer;)V") ? "update" : null;
            if (name == null) continue;
            for (AbstractInsnNode insn : method.instructions.toArray()) if (insn.getOpcode() == Opcodes.RETURN) method.instructions.insertBefore(insn, call(name + "Done"));
            if (name.equals("swap")) {
                LabelNode show = new LabelNode();
                InsnList first = new InsnList();
                first.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "com/atw/measure/Frames", name, "()Z", false));
                first.add(new JumpInsnNode(Opcodes.IFEQ, show));
                first.add(new InsnNode(Opcodes.RETURN));
                first.add(show);
                method.instructions.insert(first);
                cfg.computeFrames();
            } else method.instructions.insert(call(name));
        }
    }

    private static MethodInsnNode call(String name) { return new MethodInsnNode(Opcodes.INVOKESTATIC, "com/atw/measure/Frames", name, "()V", false); }
}
