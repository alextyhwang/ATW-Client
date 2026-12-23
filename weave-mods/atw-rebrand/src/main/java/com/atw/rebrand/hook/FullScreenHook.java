package com.atw.rebrand.hook;

import static org.objectweb.asm.Opcodes.*;

import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.tree.*;

/**
 * On the way to full screen Minecraft first sets the new size, for which LWJGL throws the window away and makes
 * another, and then does the same again for full screen itself. The size alone is enough the first time.
 */
public final class FullScreenHook extends Hook {
    public FullScreenHook() { super(CloseHook.GAME); }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        // This method is only ever called right before full screen is turned on.
        for (MethodNode method : node.methods) if (method.name.equals("updateDisplayMode") && method.desc.equals("()V"))
            for (AbstractInsnNode insn : method.instructions.toArray()) {
                if (insn.getOpcode() != INVOKESTATIC) continue;
                MethodInsnNode call = (MethodInsnNode) insn;
                if (!call.owner.equals("org/lwjgl/opengl/Display") || !call.name.equals("setDisplayMode")) continue;
                call.owner = "com/atw/rebrand/render/WindowMode";
                call.name = "next";
            }
    }
}
