package com.atw.rebrand.hook;

import static org.objectweb.asm.Opcodes.*;

import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.tree.*;

/** Menus without a world get 30 frames a second from the game. While a list moves there, they get what the screen can show. */
public final class FramesHook extends Hook {
    public FramesHook() { super(CloseHook.GAME); }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        for (MethodNode method : node.methods) if (method.name.equals("getLimitFramerate") && method.desc.equals("()I"))
            for (AbstractInsnNode insn : method.instructions.toArray()) if (insn.getOpcode() == IRETURN)
                method.instructions.insertBefore(insn, new MethodInsnNode(INVOKESTATIC, "com/atw/rebrand/skin/Turns", "frames", "(I)I", false));
    }
}
