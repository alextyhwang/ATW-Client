package com.atw.renderboost.hook;

import net.weavemc.api.Hook;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Two things OptiFine leaves out when it loads a shader pack: {@link PackWords} for its finished shaders, {@link FreshBuffers} for its pictures. */
public final class ShaderPackHook extends Hook {
    static final String SHADERS = "net/optifine/shaders/Shaders", GL = "org/lwjgl/opengl/ARBShaderObjects", OURS = "com/atw/renderboost/hook/PackWords";

    public ShaderPackHook() { super(SHADERS); }

    @Override public void transform(ClassNode node, AssemblerConfig config) {
        if (PackWords.wanted() && patch(node) == 0 | !fresh(node)) System.out.println("[ATW Render Boost] Shaders left as they are: another OptiFine");
    }

    static boolean fresh(ClassNode node) {
        boolean found = false;
        for (MethodNode method : node.methods) if (method.name.equals("setupFrameBuffer") && method.desc.equals("()V"))
            for (AbstractInsnNode insn : method.instructions.toArray()) if (insn.getOpcode() == Opcodes.RETURN) {
                method.instructions.insertBefore(insn, new MethodInsnNode(Opcodes.INVOKESTATIC, "com/atw/renderboost/hook/FreshBuffers", "clear", "()V", false));
                found = true;
            }
        return found;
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
