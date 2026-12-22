package com.atw.rebrand.hook;

import static org.objectweb.asm.Opcodes.*;

import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.tree.*;

/** Alt+F4 and the window's own X: the game asks the menu skin, which lets the launcher keep the last picture first. */
public final class CloseHook extends Hook {
    public static final String GAME = "net/minecraft/client/Minecraft";

    public CloseHook() { super(GAME); }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        for (MethodNode method : node.methods) for (AbstractInsnNode insn : method.instructions.toArray()) {
            if (insn.getOpcode() != INVOKESTATIC) continue;
            MethodInsnNode call = (MethodInsnNode) insn;
            if (!call.owner.equals("org/lwjgl/opengl/Display") || !call.name.equals("isCloseRequested") || !call.desc.equals("()Z")) continue;
            call.owner = "com/atw/rebrand/skin/Reveal";
            call.name = "closeRequested";
        }
    }
}
