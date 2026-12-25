package com.atw.measure;

import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Hears every draw, clear and copy at LWJGL's own door. Only in a start with -Datw.measure.chip=true; otherwise LWJGL stays as it is. */
public final class DrawHook extends Hook {
    public DrawHook() {
        super("org/lwjgl/opengl/GL11", "org/lwjgl/opengl/GL12", "org/lwjgl/opengl/GL14", "org/lwjgl/opengl/GL30", "org/lwjgl/opengl/GL31", "org/lwjgl/opengl/GL32", "org/lwjgl/opengl/ARBDrawInstanced",
                "org/lwjgl/opengl/ARBFramebufferObject", "org/lwjgl/opengl/EXTFramebufferBlit", "org/lwjgl/opengl/EXTMultiDrawArrays", "org/lwjgl/opengl/ARBCopyBuffer");
    }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        if (!Boolean.getBoolean("atw.measure.chip")) return;
        for (MethodNode method : node.methods) {
            if ((method.access & Opcodes.ACC_STATIC) == 0 || (method.access & Opcodes.ACC_NATIVE) != 0
                    || !method.name.matches("glDraw(Arrays|Elements|Range).*|glMultiDraw.*|glCallLists?|glBegin|glClear|glCopyTex.*|glBlit.*|glCopyBuffer.*|glTexSubImage2D")) continue;
            InsnList first = new InsnList();
            first.add(new LdcInsnNode(method.name));
            boolean plain = method.name.equals("glDrawArrays") && method.desc.equals("(III)V"), many = method.name.startsWith("glDrawArraysInstanced") && method.desc.equals("(IIII)V");
            if (plain || many) first.add(new VarInsnNode(Opcodes.ILOAD, 2)); else first.add(new InsnNode(Opcodes.ICONST_0));
            if (many) { first.add(new VarInsnNode(Opcodes.ILOAD, 3)); first.add(new InsnNode(Opcodes.IMUL)); }
            first.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "com/atw/measure/Chip", "draw", "(Ljava/lang/String;I)V", false));
            method.instructions.insert(first);
        }
        System.out.println("[ATWMEASURE] hears " + node.name);
    }
}
