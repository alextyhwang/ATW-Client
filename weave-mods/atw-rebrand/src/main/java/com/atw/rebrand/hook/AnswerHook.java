package com.atw.rebrand.hook;

import static org.objectweb.asm.Opcodes.INVOKESTATIC;

import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.tree.*;

/** The game asks for a thousand files while it starts, for up to six seconds without a look at its window. Each request gives the window a chance to answer. */
public final class AnswerHook extends Hook {
    public AnswerHook() { super("net/minecraft/client/resources/SimpleReloadableResourceManager"); }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        for (MethodNode method : node.methods) if (method.name.equals("getResource") && method.desc.startsWith("(Lnet/minecraft/util/ResourceLocation;)"))
            method.instructions.insert(new MethodInsnNode(INVOKESTATIC, "com/atw/rebrand/skin/Answers", "tick", "()V", false));
    }
}
