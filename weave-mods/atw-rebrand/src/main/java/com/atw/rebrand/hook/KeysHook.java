package com.atw.rebrand.hook;

import static org.objectweb.asm.Opcodes.*;

import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.tree.*;

/** Screens get their keys up to a twentieth of a second late. Which of Shift, Ctrl and Cmd belonged to a key is told by the events themselves, in their order. */
public final class KeysHook extends Hook {
    private static final String SCREEN = "net/minecraft/client/gui/GuiScreen";

    public KeysHook() { super(SCREEN); }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        for (MethodNode method : node.methods) if (method.name.equals("handleKeyboardInput") && method.desc.equals("()V"))
            method.instructions.insert(new MethodInsnNode(INVOKESTATIC, "com/atw/rebrand/skin/TextKeys", "event", "()V", false));
    }
}
