package com.atw.renderboost.hook;

import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** {@link com.atw.renderboost.terrain.RegionGaps} decides where a piece goes in OptiFine's Render Regions, and nothing is moved there. */
public final class RegionGapsHook extends Hook {
    static final String REGION = "net/optifine/render/VboRegion", FIELD = "atw$gaps";
    private static final String OURS = "com/atw/renderboost/terrain/RegionGaps", ANY = "Ljava/lang/Object;";

    public RegionGapsHook() { super(REGION); }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        if (change(node)) { cfg.computeFrames(); com.atw.renderboost.terrain.RegionGaps.placed(); }
        else System.out.println("[ATW Render Boost] The ground's buffers are left to OptiFine: another OptiFine");
    }

    static boolean change(ClassNode node) {
        for (String[] field : new String[][]{{"glBufferId", "I"}, {"capacity", "I"}, {"positionTop", "I"}, {"sizeUsed", "I"}, {"vertexBytes", "I"}, {"rangeList", "Lnet/optifine/util/LinkedList;"}, {"compactRangeLast", "Lnet/optifine/render/VboRange;"}})
            if (node.fields.stream().noneMatch(f -> f.name.equals(field[0]) && f.desc.equals(field[1]) && (f.access & Opcodes.ACC_PUBLIC) != 0)) return false;
        MethodNode close = null, write = null;
        for (MethodNode method : node.methods) {
            if (method.name.equals("compactRanges") && method.desc.equals("(I)V")) close = method;
            if (method.name.equals("bufferData") && method.desc.equals("(Ljava/nio/ByteBuffer;Lnet/optifine/render/VboRange;)V")) write = method;
        }
        if (close == null || write == null) return false;
        node.fields.add(new FieldNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_SYNTHETIC, FIELD, ANY, null, null));

        LabelNode theirs = new LabelNode();
        InsnList ours = known();
        ours.add(new VarInsnNode(Opcodes.ALOAD, 0));
        ours.add(new VarInsnNode(Opcodes.ALOAD, 0));
        ours.add(new FieldInsnNode(Opcodes.GETFIELD, REGION, FIELD, ANY));
        ours.add(new VarInsnNode(Opcodes.ALOAD, 1));
        ours.add(new VarInsnNode(Opcodes.ALOAD, 2));
        ours.add(new MethodInsnNode(Opcodes.INVOKESTATIC, OURS, "write", "(Lnet/optifine/render/VboRegion;Ljava/lang/Object;Ljava/nio/ByteBuffer;Lnet/optifine/render/VboRange;)Z", false));
        ours.add(new JumpInsnNode(Opcodes.IFEQ, theirs));
        ours.add(new InsnNode(Opcodes.RETURN));
        ours.add(theirs);
        write.instructions.insert(ours);

        LabelNode move = new LabelNode();
        InsnList still = known();
        still.add(new VarInsnNode(Opcodes.ALOAD, 0));
        still.add(new FieldInsnNode(Opcodes.GETFIELD, REGION, FIELD, ANY));
        still.add(new JumpInsnNode(Opcodes.IFNULL, move));
        still.add(new InsnNode(Opcodes.RETURN));
        still.add(move);
        close.instructions.insert(still);
        return true;
    }

    /** this.atw$gaps = RegionGaps.of(this, this.atw$gaps) */
    private static InsnList known() {
        InsnList list = new InsnList();
        for (int i = 0; i < 3; i++) list.add(new VarInsnNode(Opcodes.ALOAD, 0));
        list.add(new FieldInsnNode(Opcodes.GETFIELD, REGION, FIELD, ANY));
        list.add(new MethodInsnNode(Opcodes.INVOKESTATIC, OURS, "of", "(Lnet/optifine/render/VboRegion;Ljava/lang/Object;)Ljava/lang/Object;", false));
        list.add(new FieldInsnNode(Opcodes.PUTFIELD, REGION, FIELD, ANY));
        return list;
    }
}
