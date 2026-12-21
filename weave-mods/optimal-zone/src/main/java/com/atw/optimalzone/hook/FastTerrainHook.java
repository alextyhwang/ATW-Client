package com.atw.optimalzone.hook;

import com.atw.optimalzone.render.RenderOptions;
import net.weavemc.api.Hook;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Avoid reading the BlockPos of an already visited neighbor in OptiFine's breadth-first walk. */
public final class FastTerrainHook extends Hook implements Opcodes {
    private static final String GLOBAL = "net/minecraft/client/renderer/RenderGlobal";
    private static final String CHUNK = "net/minecraft/client/renderer/chunk/RenderChunk";
    private static final String FACE = "Lnet/minecraft/util/EnumFacing;";
    private static final String OFFSET = "(Lnet/minecraft/util/BlockPos;L" + CHUNK + ";" + FACE + "ZI)L" + CHUNK + ";";
    private static final String FAST = "atw$unvisitedOffset";

    private static final String VISIT = "com/atw/optimalzone/hook/FastTerrainChunk";
    private static final String VISITED = "atw$visited";

    public FastTerrainHook() {
        super(GLOBAL, CHUNK);
    }

    @Override public void transform(ClassNode owner, AssemblerConfig config) {
        if (!RenderOptions.FAST_TERRAIN) return;
        if (CHUNK.equals(owner.name)) {
            if (installVisitCheck(owner)) {
                config.computeFrames();
                System.out.println("[ATW Overlay] Verified terrain frame marker");
            }
        } else if (install(owner)) {
            config.computeFrames();
            System.out.println("[ATW Overlay] Installed terrain neighbor precheck");
        }
    }

    // Class load order is not guaranteed. Add the accessor inside RenderChunk
    // so RenderGlobal never has to link a potentially private or absent field.
    static boolean installVisitCheck(ClassNode owner) {
        if (!CHUNK.equals(owner.name) || owner.interfaces.contains(VISIT)
                || owner.fields.stream().noneMatch(f -> f.name.equals("frameIndex") && f.desc.equals("I")
                && (f.access & (ACC_STATIC | ACC_FINAL | ACC_VOLATILE)) == 0)) return false;
        MethodNode setter = null;
        for (MethodNode method : owner.methods) {
            if (method.name.equals(VISITED)) return false;
            if (method.name.equals("setFrameIndex") && method.desc.equals("(I)Z")) setter = method;
        }
        if (setter == null || (setter.access & (ACC_STATIC | ACC_SYNCHRONIZED)) != 0
                || (setter.tryCatchBlocks != null && !setter.tryCatchBlocks.isEmpty())) return false;
        AbstractInsnNode[] code = java.util.Arrays.stream(setter.instructions.toArray())
                .filter(n -> n.getOpcode() >= 0).toArray(AbstractInsnNode[]::new);
        if (code.length != 11 || !local(code[0], ALOAD, 0) || !marker(code[1], GETFIELD)
                || !local(code[2], ILOAD, 1) || !(code[3] instanceof JumpInsnNode changed)
                || changed.getOpcode() != IF_ICMPNE || next(changed.label) != code[6]
                || code[4].getOpcode() != ICONST_0 || code[5].getOpcode() != IRETURN
                || !local(code[6], ALOAD, 0) || !local(code[7], ILOAD, 1) || !marker(code[8], PUTFIELD)
                || code[9].getOpcode() != ICONST_1 || code[10].getOpcode() != IRETURN) return false;

        MethodNode read = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC, VISITED, "(I)Z", null, null);
        LabelNode different = new LabelNode();
        read.instructions.add(new VarInsnNode(ALOAD, 0));
        read.instructions.add(new FieldInsnNode(GETFIELD, CHUNK, "frameIndex", "I"));
        read.instructions.add(new VarInsnNode(ILOAD, 1));
        read.instructions.add(new JumpInsnNode(IF_ICMPNE, different));
        read.instructions.add(new InsnNode(ICONST_1));
        read.instructions.add(new InsnNode(IRETURN));
        read.instructions.add(different);
        read.instructions.add(new InsnNode(ICONST_0));
        read.instructions.add(new InsnNode(IRETURN));
        owner.interfaces.add(VISIT);
        owner.methods.add(read);
        return true;
    }

    private static boolean marker(AbstractInsnNode n, int opcode) {
        return n instanceof FieldInsnNode f && f.getOpcode() == opcode && CHUNK.equals(f.owner)
                && f.name.equals("frameIndex") && f.desc.equals("I");
    }

    static boolean install(ClassNode owner) {
        if (!GLOBAL.equals(owner.name)) return false;
        MethodNode setup = null, offset = null;
        for (MethodNode method : owner.methods) {
            if (method.name.equals(FAST)) return false;
            if (method.name.equals("setupTerrain") && method.desc.equals(
                    "(Lnet/minecraft/entity/Entity;DLnet/minecraft/client/renderer/culling/ICamera;IZ)V")) setup = method;
            if (method.name.equals("getRenderChunkOffset") && method.desc.equals(OFFSET)) offset = method;
        }
        if (setup == null || offset == null || (setup.access & ACC_STATIC) != 0
                || (offset.access & (ACC_STATIC | ACC_SYNCHRONIZED)) != 0
                || (offset.tryCatchBlocks != null && !offset.tryCatchBlocks.isEmpty()))
            return false;
        MethodInsnNode site = null;
        for (AbstractInsnNode n : setup.instructions) {
            if (!(n instanceof MethodInsnNode call) || call.getOpcode() != INVOKESPECIAL
                    || !call.owner.equals(GLOBAL) || !call.name.equals(offset.name) || !call.desc.equals(OFFSET)) continue;
            // The two exits must lead to exactly the same next direction.
            if (site != null || !(next(call) instanceof VarInsnNode store) || store.getOpcode() != ASTORE
                    || !local(next(store), ALOAD, store.var)
                    || !(next(next(store)) instanceof JumpInsnNode absent) || absent.getOpcode() != IFNULL
                    || !local(next(absent), ALOAD, store.var) || !local(next(next(absent)), ILOAD, 5)
                    || !(next(next(next(absent))) instanceof MethodInsnNode frame)
                    || !invoke(frame, "setFrameIndex", "(I)Z")
                    || !(next(frame) instanceof JumpInsnNode seen) || seen.getOpcode() != IFEQ
                    || seen.label != absent.label) return false;
            site = call;
        }
        if (site == null) return false;

        // Keep the live range checks and the original method for any other callers.
        // The additional frame argument uses slot 6 only until OptiFine stores its neighbor there.
        MethodNode fast = new MethodNode(ACC_PRIVATE | ACC_SYNTHETIC, FAST, OFFSET.replace("ZI)", "ZII)"), null, null);
        offset.accept(fast);
        AbstractInsnNode first = offsetStart(fast);
        if (first == null) return false;
        LabelNode original = new LabelNode();
        InsnList check = new InsnList();
        check.add(new InsnNode(DUP));
        check.add(new TypeInsnNode(INSTANCEOF, VISIT)); // false for null and unsupported versions
        check.add(new JumpInsnNode(IFEQ, original));
        check.add(new InsnNode(DUP));
        check.add(new TypeInsnNode(CHECKCAST, VISIT));
        check.add(new VarInsnNode(ILOAD, 6));
        check.add(new MethodInsnNode(INVOKEINTERFACE, VISIT, VISITED, "(I)Z", true));
        check.add(new JumpInsnNode(IFEQ, original));
        check.add(new InsnNode(POP));
        check.add(new InsnNode(ACONST_NULL));
        check.add(new InsnNode(ARETURN));
        check.add(original);
        fast.instructions.insert(first, check);
        owner.methods.add(fast);
        setup.instructions.insertBefore(site, new VarInsnNode(ILOAD, 5));
        site.name = FAST;
        site.desc = fast.desc;
        return true;
    }

    private static AbstractInsnNode offsetStart(MethodNode method) {
        AbstractInsnNode n = method.instructions.getFirst();
        while (n != null && n.getOpcode() < 0) n = n.getNext();
        if (!local(n, ALOAD, 2) || !local(next(n), ALOAD, 3)) return null;
        n = next(next(n));
        if (!(n instanceof MethodInsnNode call) || !invoke(call, "getRenderChunkNeighbour", "(" + FACE + ")L" + CHUNK + ";")
                || !local(next(n), ASTORE, 6)) return null;
        // Only the normal position and distance reads can be bypassed. In
        // particular, never bypass an injected callback or a field write.
        AbstractInsnNode previous = n;
        boolean returnsNeighbor = false;
        for (AbstractInsnNode p = next(n); p != null; previous = p, p = next(p)) {
            if (p.getOpcode() == ASTORE && p != next(n) && local(p, ASTORE, 6)) return null;
            if (p.getOpcode() == ARETURN && previous.getOpcode() != ACONST_NULL) {
                if (!local(previous, ALOAD, 6)) return null;
                returnsNeighbor = true;
            }
            if (p instanceof MethodInsnNode getter) {
                if (!invoke(getter, "getPosition", "()Lnet/minecraft/util/BlockPos;")
                        && !(getter.getOpcode() == INVOKEVIRTUAL && getter.owner.equals("net/minecraft/util/BlockPos")
                        && getter.desc.equals("()I") && (getter.name.equals("getX")
                        || getter.name.equals("getY") || getter.name.equals("getZ")))) return null;
            } else if (p instanceof FieldInsnNode field) {
                if (field.getOpcode() != GETFIELD || !field.owner.equals(GLOBAL)
                        || !field.name.equals("renderDistanceSq") || !field.desc.equals("I")) return null;
            } else switch (p.getOpcode()) {
                case ALOAD, ASTORE, ILOAD, ISTORE, IFNONNULL, IF_ICMPLE, IFEQ,
                        ACONST_NULL, ARETURN, ISUB, IMUL, IADD -> { }
                default -> { return null; }
            }
        }
        return returnsNeighbor ? n : null;
    }

    private static boolean invoke(MethodInsnNode call, String name, String desc) {
        return call.getOpcode() == INVOKEVIRTUAL && call.owner.equals(CHUNK)
                && call.name.equals(name) && call.desc.equals(desc);
    }

    private static boolean local(AbstractInsnNode n, int opcode, int slot) {
        return n instanceof VarInsnNode v && v.getOpcode() == opcode && v.var == slot;
    }

    private static AbstractInsnNode next(AbstractInsnNode n) {
        do n = n.getNext(); while (n != null && n.getOpcode() < 0);
        return n;
    }
}
