package com.atw.rebrand.hook;

import static org.objectweb.asm.Opcodes.*;

import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.tree.*;

/** Lets the menu skin swap the button click for its own. Every other sound passes through. */
public final class SoundHook extends Hook {
    public static final String HANDLER = "net/minecraft/client/audio/SoundHandler";
    private static final String SOUND = "Lnet/minecraft/client/audio/ISound;";

    public SoundHook() { super(HANDLER); }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        for (MethodNode method : node.methods) {
            if (!method.name.equals("playSound") || !method.desc.equals("(" + SOUND + ")V")) continue;
            InsnList code = new InsnList();
            code.add(new VarInsnNode(ALOAD, 1));
            code.add(new MethodInsnNode(INVOKESTATIC, "com/atw/rebrand/skin/Sounds", "replace", "(" + SOUND + ")" + SOUND, false));
            code.add(new VarInsnNode(ASTORE, 1));
            method.instructions.insert(code);
        }
    }
}
