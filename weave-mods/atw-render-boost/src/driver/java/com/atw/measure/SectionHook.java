package com.atw.measure;

import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Hears the names of the sections Minecraft has for its own pie chart. */
public final class SectionHook extends Hook {
    public SectionHook() { super("net/minecraft/profiler/Profiler"); }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        for (MethodNode method : node.methods) if (method.name.equals("startSection") && method.desc.equals("(Ljava/lang/String;)V")) {
            InsnList first = new InsnList();
            first.add(new VarInsnNode(Opcodes.ALOAD, 1));
            first.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "com/atw/measure/Sampler", "section", "(Ljava/lang/String;)V", false));
            method.instructions.insert(first);
        }
    }
}
