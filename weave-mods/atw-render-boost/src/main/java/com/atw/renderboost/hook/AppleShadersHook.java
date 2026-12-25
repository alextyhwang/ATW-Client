package com.atw.renderboost.hook;

import net.weavemc.api.Hook;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Hands OptiFine's finished shaders through {@link AppleShaders}, on a Mac only. */
public final class AppleShadersHook extends Hook {
    static final String SHADERS = "net/optifine/shaders/Shaders", GL = "org/lwjgl/opengl/ARBShaderObjects", OURS = "com/atw/renderboost/hook/AppleShaders";

    public AppleShadersHook() { super(SHADERS); }

    @Override public void transform(ClassNode node, AssemblerConfig config) {
        if (AppleShaders.wanted() && patch(node) == 0) System.out.println("[ATW Render Boost] Shaders left as they are: another OptiFine");
    }

    static int patch(ClassNode node) {
        int found = 0;
        for (MethodNode method : node.methods) for (AbstractInsnNode insn : method.instructions.toArray()) {
            if (insn.getOpcode() != Opcodes.INVOKESTATIC) continue;
            MethodInsnNode call = (MethodInsnNode) insn;
            if (!call.owner.equals(GL) || !call.name.equals("glShaderSourceARB") || !call.desc.equals("(ILjava/lang/CharSequence;)V")) continue;
            // The source is on top.
            method.instructions.insertBefore(insn, new MethodInsnNode(Opcodes.INVOKESTATIC, OURS, "fit", "(Ljava/lang/CharSequence;)Ljava/lang/CharSequence;", false));
            found++;
        }
        return found;
    }
}
