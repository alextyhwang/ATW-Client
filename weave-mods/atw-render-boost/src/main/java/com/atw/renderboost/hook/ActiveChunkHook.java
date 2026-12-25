package com.atw.renderboost.hook;

import net.weavemc.api.Hook;
import org.objectweb.asm.tree.*;

import static org.objectweb.asm.Opcodes.*;

/** Avoid adding the same square of chunks for every player sharing a chunk. */
public final class ActiveChunkHook extends Hook {
    private static final String WORLD = "net/minecraft/world/World";
    private static final String CENTERS = "com/atw/renderboost/hook/ChunkCenters";

    static final String CLIENT = "net/minecraft/client/multiplayer/WorldClient";
    private static final String BITS = "com/atw/renderboost/tick/ActiveChunks", VISITED = BITS + "$Visited", CHUNK = "net/minecraft/world/chunk/Chunk";

    public ActiveChunkHook() { super(WORLD, CLIENT); }

    @Override public void transform(ClassNode node, AssemblerConfig config) {
        if (!Boolean.parseBoolean(System.getProperty("atw.renderboost.uniqueChunks", "true"))) return;
        if (CLIENT.equals(node.name)) {
            if (visits(node)) config.computeFrames();
            else System.out.println("[ATW Render Boost] A tick's work stays as it was: another WorldClient");
            return;
        }
        for (MethodNode method : node.methods) {
            if ("setActivePlayerChunksAndCheckLight".equals(method.name) && "()V".equals(method.desc)
                    && patch(method)) {
                config.computeFrames();
                System.out.println("[ATW Render Boost] Installed client chunk center deduplication");
            }
        }
    }

    /** The client's world says when it begins, and visits its chunks through ActiveChunks. */
    static boolean visits(ClassNode node) {
        MethodNode update = null;
        for (MethodNode method : node.methods) {
            if (method.name.equals("atw$visit")) return false;
            if (!NameParseHookStage.logicalName(method.name).equals("updateBlocks") || !method.desc.equals("()V")) continue;
            if (update != null) return false;
            update = method;
        }
        if (update == null) return false;
        MethodInsnNode collect = null, visit = null;
        for (AbstractInsnNode insn : update.instructions) if (insn instanceof MethodInsnNode) {
            MethodInsnNode call = (MethodInsnNode) insn;
            if (call.getOpcode() == INVOKESPECIAL && call.owner.equals(WORLD) && call.desc.equals("()V") && NameParseHookStage.logicalName(call.name).equals("updateBlocks")) {
                if (collect != null) return false;
                collect = call;
            } else if (call.name.equals("playMoodSoundAndCheckLight")) {
                if (visit != null) return false;
                visit = call;
            }
        }
        if (collect == null || visit == null || !visit.desc.equals("(IIL" + CHUNK + ";)V")) return false;
        update.instructions.insert(new MethodInsnNode(INVOKESTATIC, BITS, "begin", "()V", false));
        LabelNode sets = new LabelNode();
        InsnList bits = new InsnList();
        bits.add(new VarInsnNode(ALOAD, 0));
        bits.add(new MethodInsnNode(INVOKESTATIC, BITS, "visit", "(L" + VISITED + ";)Z", false));
        bits.add(new JumpInsnNode(IFEQ, sets));
        bits.add(new InsnNode(RETURN));
        bits.add(sets);
        update.instructions.insert(collect, bits);
        update.maxStack = Math.max(update.maxStack, 1);
        MethodNode one = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC, "atw$visit", "(II)V", null, null);
        one.visitVarInsn(ALOAD, 0);
        for (int i = 1; i <= 2; i++) {
            one.visitVarInsn(ILOAD, i);
            one.visitInsn(ICONST_4);
            one.visitInsn(ISHL);
        }
        one.visitVarInsn(ALOAD, 0);
        one.visitVarInsn(ILOAD, 1);
        one.visitVarInsn(ILOAD, 2);
        one.visitMethodInsn(INVOKEVIRTUAL, node.name, "getChunkFromChunkCoords", "(II)L" + CHUNK + ";", false);
        one.visitMethodInsn(INVOKEVIRTUAL, visit.owner, visit.name, visit.desc, false);
        one.visitInsn(RETURN);
        one.visitMaxs(6, 3);
        node.methods.add(one);
        node.interfaces.add(VISITED);
        return true;
    }

    // Match the two nested radius loops up to the outer player increment. Retain
    // the original first insertion order, player iteration and random light check.
    static boolean patch(MethodNode method) {
        for (AbstractInsnNode insn : method.instructions.toArray()) {
            if (!(insn instanceof MethodInsnNode)) continue;
            MethodInsnNode call = (MethodInsnNode) insn;
            if (!WORLD.equals(call.owner) || !"getRenderDistanceChunks".equals(call.name)
                    || !"()I".equals(call.desc)) continue;
            AbstractInsnNode store = next(call);
            if (!local(store, ISTORE, 5)) return false;
            AbstractInsnNode p = next(store);
            if (!local(p, ILOAD, 5) || !op(p = next(p), INEG) || !local(p = next(p), ISTORE, 6)
                    || !local(p = next(p), ILOAD, 6) || !local(p = next(p), ILOAD, 5)
                    || !op(p = next(p), IF_ICMPGT)) return false;
            LabelNode exit = ((JumpInsnNode)p).label;
            if (!increment(next(exit), 1)) return false;
            if (!local(p = next(p), ILOAD, 5) || !op(p = next(p), INEG) || !local(p = next(p), ISTORE, 7)
                    || !local(p = next(p), ILOAD, 7) || !local(p = next(p), ILOAD, 5)
                    || !op(p = next(p), IF_ICMPGT)) return false;
            AbstractInsnNode insertion = next(p);
            if (!local(p = insertion, ALOAD, 0)
                    || !op(p = next(p), GETFIELD) || !"activeChunkSet".equals(((FieldInsnNode)p).name)
                    || !op(p = next(p), NEW) || !"net/minecraft/world/ChunkCoordIntPair".equals(((TypeInsnNode)p).desc)
                    || !op(p = next(p), DUP) || !local(p = next(p), ILOAD, 6) || !local(p = next(p), ILOAD, 3)
                    || !op(p = next(p), IADD) || !local(p = next(p), ILOAD, 7) || !local(p = next(p), ILOAD, 4)
                    || !op(p = next(p), IADD) || !op(p = next(p), INVOKESPECIAL)
                    || !op(p = next(p), INVOKEINTERFACE) || !"java/util/Set".equals(((MethodInsnNode)p).owner)
                    || !"add".equals(((MethodInsnNode)p).name) || !op(p = next(p), POP)
                    || !increment(p = next(p), 7)) return false;
            AbstractInsnNode advance = p;
            if (!op(p = next(p), GOTO) || !increment(p = next(p), 6)
                    || !op(p = next(p), GOTO) || next(p) != next(exit)) return false;

            int seen = method.maxLocals++;
            InsnList init = new InsnList();
            init.add(new VarInsnNode(ALOAD, 0));
            init.add(new FieldInsnNode(GETFIELD, WORLD, "isRemote", "Z"));
            init.add(new MethodInsnNode(INVOKESTATIC, CENTERS, "begin", "(Z)L" + CENTERS + ";", false));
            init.add(new VarInsnNode(ASTORE, seen));
            method.instructions.insert(init);
            InsnList test = new InsnList();
            test.add(new VarInsnNode(ALOAD, seen));
            for (int i = 3; i <= 5; i++) test.add(new VarInsnNode(ILOAD, i));
            test.add(new MethodInsnNode(INVOKESTATIC, CENTERS, "duplicate", "(L" + CENTERS + ";III)Z", false));
            test.add(new JumpInsnNode(IFNE, exit));
            method.instructions.insert(store, test);
            // Skip only Set.add(new ChunkCoordIntPair(...)) when that chunk
            // was already inserted. Both loops keep their original order.
            LabelNode skip = new LabelNode();
            method.instructions.insertBefore(advance, skip);
            InsnList overlap = new InsnList();
            overlap.add(new VarInsnNode(ALOAD, seen));
            overlap.add(new VarInsnNode(ILOAD, 6));
            overlap.add(new VarInsnNode(ILOAD, 7));
            overlap.add(new MethodInsnNode(INVOKESTATIC, CENTERS, "covered", "(L" + CENTERS + ";II)Z", false));
            overlap.add(new JumpInsnNode(IFNE, skip));
            method.instructions.insertBefore(insertion, overlap);
            method.maxStack = Math.max(4, method.maxStack);
            return true;
        }
        return false;
    }

    private static boolean op(AbstractInsnNode n, int opcode) { return n != null && n.getOpcode() == opcode; }
    private static boolean local(AbstractInsnNode n, int opcode, int slot) {
        return op(n, opcode) && ((VarInsnNode)n).var == slot;
    }
    private static boolean increment(AbstractInsnNode n, int slot) {
        return n instanceof IincInsnNode && ((IincInsnNode)n).var == slot && ((IincInsnNode)n).incr == 1;
    }
    private static AbstractInsnNode next(AbstractInsnNode n) {
        do { n = n.getNext(); } while (n != null && n.getOpcode() < 0);
        return n;
    }
}
