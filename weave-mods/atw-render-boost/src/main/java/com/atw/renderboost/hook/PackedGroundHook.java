package com.atw.renderboost.hook;

import com.atw.renderboost.ground.PackedGround;
import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Tells {@link PackedGround} what OptiFine does with the ground's buffers. All three places or none: a second buffer that misses a change would show wrong ground. */
public final class PackedGroundHook extends Hook implements Opcodes {
    static final String REGION = "net/optifine/render/VboRegion", RANGE = "net/optifine/render/VboRange", OURS = "com/atw/renderboost/ground/PackedGround", LAYER = "Lnet/minecraft/util/EnumWorldBlockLayer;";

    public PackedGroundHook() { super(REGION); }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        if (change(node)) return;
        PackedGround.on = false;
        System.out.println("[ATW Render Boost] Ground is not packed: another VboRegion");
    }

    static boolean change(ClassNode node) {
        MethodNode send = method(node, "bufferData", "(Ljava/nio/ByteBuffer;L" + RANGE + ";)V"), move = method(node, "copyVboData", "(III)V"), drop = method(node, "deleteGlBuffers", "()V");
        if (send == null || move == null || drop == null || node.fields.stream().noneMatch(field -> field.name.equals("layer") && field.desc.equals(LAYER))) return false;
        AbstractInsnNode sent = null;
        for (AbstractInsnNode insn : send.instructions) if (insn instanceof MethodInsnNode && ((MethodInsnNode) insn).name.equals("glBufferSubData")) {
            if (sent != null) return false;
            sent = insn;
        }
        if (sent == null) return false;
        InsnList after = new InsnList();
        after.add(new VarInsnNode(ALOAD, 0));
        after.add(new VarInsnNode(ALOAD, 1));
        after.add(new VarInsnNode(ALOAD, 2));
        after.add(new VarInsnNode(ALOAD, 0));
        after.add(new FieldInsnNode(GETFIELD, REGION, "layer", LAYER));
        after.add(new MethodInsnNode(INVOKESTATIC, OURS, "sent", "(L" + REGION + ";Ljava/nio/ByteBuffer;L" + RANGE + ";" + LAYER + ")V", false));
        send.instructions.insert(sent, after);
        send.maxStack = Math.max(send.maxStack, 4);
        for (AbstractInsnNode insn : move.instructions.toArray()) if (insn.getOpcode() == RETURN) {
            InsnList end = new InsnList();
            end.add(new VarInsnNode(ALOAD, 0));
            for (int i = 1; i < 4; i++) end.add(new VarInsnNode(ILOAD, i));
            end.add(new MethodInsnNode(INVOKESTATIC, OURS, "moved", "(L" + REGION + ";III)V", false));
            move.instructions.insertBefore(insn, end);
        }
        move.maxStack = Math.max(move.maxStack, 4);
        InsnList first = new InsnList();
        first.add(new VarInsnNode(ALOAD, 0));
        first.add(new MethodInsnNode(INVOKESTATIC, OURS, "dropped", "(L" + REGION + ";)V", false));
        drop.instructions.insert(first);
        drop.maxStack = Math.max(drop.maxStack, 1);
        return true;
    }

    private static MethodNode method(ClassNode node, String name, String desc) {
        for (MethodNode method : node.methods) if (method.name.equals(name) && method.desc.equals(desc)) return method;
        return null;
    }
}
