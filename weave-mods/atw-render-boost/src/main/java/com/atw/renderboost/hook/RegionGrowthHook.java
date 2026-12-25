package com.atw.renderboost.hook;

import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Lets {@link com.atw.renderboost.terrain.RegionGrowth} make OptiFine's Render Regions larger. */
public final class RegionGrowthHook extends Hook {
    static final String REGION = "net/optifine/render/VboRegion";
    private static final String OURS = "com/atw/renderboost/terrain/RegionGrowth", NUMBERS = "Ljava/nio/IntBuffer;";

    public RegionGrowthHook() { super(REGION); }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        if (change(node)) cfg.computeFrames();
        else System.out.println("[ATW Render Boost] Render Regions grow as OptiFine lets them: another OptiFine");
    }

    static boolean change(ClassNode node) {
        for (String[] field : new String[][]{{"glBufferId", "I"}, {"capacity", "I"}, {"vertexBytes", "I"}, {"positionTop", "I"}, {"rangeList", "Lnet/optifine/util/LinkedList;"}, {"bufferIndexVertex", NUMBERS}, {"bufferCountVertex", NUMBERS}})
            if (node.fields.stream().noneMatch(f -> f.name.equals(field[0]) && f.desc.equals(field[1]) && (f.access & Opcodes.ACC_PUBLIC) != 0 && (f.access & Opcodes.ACC_FINAL) == 0)) return false;
        MethodNode grow = null, write = null;
        for (MethodNode method : node.methods) {
            if (method.name.equals("expandVbo") && method.desc.equals("(I)V")) grow = method;
            if (method.name.equals("bufferData") && method.desc.equals("(Ljava/nio/ByteBuffer;Lnet/optifine/render/VboRange;)V")) write = method;
        }
        if (grow == null || write == null) return false;
        LabelNode theirs = new LabelNode();
        InsnList ours = new InsnList(), before = new InsnList();
        ours.add(new VarInsnNode(Opcodes.ALOAD, 0));
        ours.add(new VarInsnNode(Opcodes.ILOAD, 1));
        ours.add(new MethodInsnNode(Opcodes.INVOKESTATIC, OURS, "grow", "(L" + REGION + ";I)Z", false));
        ours.add(new JumpInsnNode(Opcodes.IFEQ, theirs));
        ours.add(new InsnNode(Opcodes.RETURN));
        ours.add(theirs);
        grow.instructions.insert(ours);
        before.add(new VarInsnNode(Opcodes.ALOAD, 0));
        before.add(new MethodInsnNode(Opcodes.INVOKESTATIC, OURS, "before", "(L" + REGION + ";)V", false));
        write.instructions.insert(before);
        return true;
    }
}
