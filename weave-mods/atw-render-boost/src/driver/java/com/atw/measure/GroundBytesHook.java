package com.atw.measure;

import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Shows {@link GroundBytes} every piece of ground on its way to the graphics card. */
public final class GroundBytesHook extends Hook {
    private static final String REGION = "net/optifine/render/VboRegion";

    public GroundBytesHook() { super(REGION, "net/minecraft/client/renderer/vertex/VertexBuffer"); }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        boolean region = node.name.equals(REGION);
        for (MethodNode method : node.methods) {
            if (!method.name.equals("bufferData") || !method.desc.startsWith("(Ljava/nio/ByteBuffer;")) continue;
            InsnList first = new InsnList();
            first.add(new VarInsnNode(Opcodes.ALOAD, 1));
            first.add(new VarInsnNode(Opcodes.ALOAD, region ? 2 : 0));
            first.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "com/atw/measure/GroundBytes", "wrote", "(Ljava/nio/ByteBuffer;Ljava/lang/Object;)V", false));
            method.instructions.insert(first);
        }
    }
}
