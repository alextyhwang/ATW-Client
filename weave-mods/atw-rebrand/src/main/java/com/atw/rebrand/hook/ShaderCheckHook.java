package com.atw.rebrand.hook;

import com.atw.rebrand.ATWRebrand;
import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/**
 * OptiFine asks whether a program may run before it has told it which textures to use, and throws it away on a no. NVIDIA's
 * driver says yes; Mesa rightly says no while a shadow map and a picture still share the first place, as in BSL. A program that
 * linked is kept, and is fine once OptiFine has set it up.
 */
public final class ShaderCheckHook extends Hook {
    private static final int LINK_STATUS = 35714, VALIDATE_STATUS = 35715;

    public ShaderCheckHook() { super("net/optifine/shaders/Shaders"); }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        int changed = 0;
        for (MethodNode method : node.methods) if (method.name.equals("setupProgram")) changed += change(method);
        if (changed != 1) ATWRebrand.log("Shader programs are checked as OptiFine does: " + changed + " places.");
    }

    static int change(MethodNode method) {
        int changed = 0;
        for (AbstractInsnNode insn : method.instructions.toArray()) {
            if (!(insn instanceof LdcInsnNode ask) || !Integer.valueOf(VALIDATE_STATUS).equals(ask.cst)) continue;
            if (insn.getNext() instanceof MethodInsnNode call && call.getOpcode() == Opcodes.INVOKESTATIC && call.desc.equals("(II)I")) {
                ask.cst = LINK_STATUS;
                changed++;
            }
        }
        return changed;
    }
}
