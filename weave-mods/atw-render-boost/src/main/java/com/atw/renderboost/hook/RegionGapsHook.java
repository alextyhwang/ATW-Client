package com.atw.renderboost.hook;

import static com.atw.renderboost.hook.HookSupport.named;

import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** {@link com.atw.renderboost.terrain.RegionGaps} decides where a piece goes in OptiFine's Render Regions, and nothing is moved there. */
public final class RegionGapsHook extends Hook {
    static final String REGION = "net/optifine/render/VboRegion", FIELD = "atw$gaps", BUFFER = "net/minecraft/client/renderer/vertex/VertexBuffer", RANGE = "Lnet/optifine/render/VboRange;";
    private static final String OURS = "com/atw/renderboost/terrain/RegionGaps", ANY = "Ljava/lang/Object;", PIECE = "com/atw/renderboost/terrain/RegionPiece", LAYER = "Lnet/minecraft/util/EnumWorldBlockLayer;";

    public RegionGapsHook() { super(REGION, BUFFER); }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        if (node.name.equals(BUFFER)) {
            if (piece(node)) { cfg.computeFrames(); com.atw.renderboost.terrain.RegionGaps.pieces(); }
            return;
        }
        if (change(node)) {
            if (chains(node)) com.atw.renderboost.terrain.RegionGaps.chains();
            cfg.computeFrames();
            com.atw.renderboost.terrain.RegionGaps.placed();
        }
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

    /** Further regions are thrown away with the first. After {@link #change}, which adds the field. */
    static boolean chains(ClassNode node) {
        if (node.fields.stream().noneMatch(f -> f.name.equals("layer") && f.desc.equals(LAYER))) return false;
        if (node.methods.stream().noneMatch(m -> m.name.equals("<init>") && m.desc.equals("(" + LAYER + ")V"))) return false;
        for (MethodNode method : node.methods) if (method.name.equals("deleteGlBuffers") && method.desc.equals("()V")) {
            InsnList gone = new InsnList();
            gone.add(new VarInsnNode(Opcodes.ALOAD, 0));
            gone.add(new FieldInsnNode(Opcodes.GETFIELD, REGION, FIELD, ANY));
            gone.add(new MethodInsnNode(Opcodes.INVOKESTATIC, OURS, "gone", "(" + ANY + ")V", false));
            method.instructions.insert(gone);
            MethodNode more = new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_SYNTHETIC, "atw$more", "()L" + REGION + ";", null, null);
            more.instructions.add(new TypeInsnNode(Opcodes.NEW, REGION));
            more.instructions.add(new InsnNode(Opcodes.DUP));
            more.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
            more.instructions.add(new FieldInsnNode(Opcodes.GETFIELD, REGION, "layer", LAYER));
            more.instructions.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, REGION, "<init>", "(" + LAYER + ")V", false));
            more.instructions.add(new InsnNode(Opcodes.ARETURN));
            more.maxStack = 3;
            more.maxLocals = 1;
            MethodNode number = new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_SYNTHETIC, "atw$layer", "()I", null, null);
            number.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
            number.instructions.add(new FieldInsnNode(Opcodes.GETFIELD, REGION, "layer", LAYER));
            number.instructions.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Enum", "ordinal", "()I", false));
            number.instructions.add(new InsnNode(Opcodes.IRETURN));
            number.maxStack = number.maxLocals = 1;
            node.methods.add(more);
            node.methods.add(number);
            node.interfaces.add("com/atw/renderboost/terrain/RegionMaker");
            return true;
        }
        return false;
    }

    /** VertexBuffer says when it sends a piece, and can move to another region. */
    static boolean piece(ClassNode node) {
        String region = "L" + REGION + ";";
        if (node.fields.stream().noneMatch(f -> f.name.equals("vboRange") && f.desc.equals(RANGE)) || node.methods.stream().noneMatch(m -> m.name.equals("setVboRegion") && m.desc.equals("(" + region + ")V"))) return false;
        for (MethodNode method : node.methods) if (named(method.name, "bufferData") && method.desc.equals("(Ljava/nio/ByteBuffer;)V")) {
            InsnList sends = new InsnList();
            sends.add(new VarInsnNode(Opcodes.ALOAD, 0));
            sends.add(new VarInsnNode(Opcodes.ALOAD, 0));
            sends.add(new FieldInsnNode(Opcodes.GETFIELD, BUFFER, "vboRange", RANGE));
            sends.add(new MethodInsnNode(Opcodes.INVOKESTATIC, OURS, "sends", "(L" + PIECE + ";" + RANGE + ")V", false));
            method.instructions.insert(sends);
            MethodNode to = new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_SYNTHETIC, "atw$to", "(" + region + ")" + RANGE, null, null);
            to.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
            to.instructions.add(new VarInsnNode(Opcodes.ALOAD, 1));
            to.instructions.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, BUFFER, "setVboRegion", "(" + region + ")V", false));
            to.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
            to.instructions.add(new FieldInsnNode(Opcodes.GETFIELD, BUFFER, "vboRange", RANGE));
            to.instructions.add(new InsnNode(Opcodes.ARETURN));
            to.maxStack = to.maxLocals = 2;
            node.methods.add(to);
            node.interfaces.add(PIECE);
            return true;
        }
        return false;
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
