package com.atw.renderboost.hook;

import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** {@link com.atw.renderboost.terrain.Unbuilt} keeps buffers back in which nothing was built. */
public final class UnbuiltHook extends Hook {
    static final String UPLOAD = "net/minecraft/client/renderer/VertexBufferUploader", MESH = "net/minecraft/client/renderer/WorldRenderer";

    public UnbuiltHook() { super(UPLOAD); }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) { if (change(node)) cfg.computeFrames(); }

    static boolean change(ClassNode node) {
        for (MethodNode method : node.methods) if (method.name.equals("draw") && method.desc.equals("(L" + MESH + ";)V")) {
            InsnList first = new InsnList();
            LabelNode send = new LabelNode();
            first.add(new VarInsnNode(Opcodes.ALOAD, 1));
            first.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "com/atw/renderboost/terrain/Unbuilt", "keep", "(L" + MESH + ";)Z", false));
            first.add(new JumpInsnNode(Opcodes.IFEQ, send));
            first.add(new InsnNode(Opcodes.RETURN));
            first.add(send);
            method.instructions.insert(first);
            return true;
        }
        return false;
    }
}
