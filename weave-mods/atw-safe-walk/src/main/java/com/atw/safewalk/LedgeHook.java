package com.atw.safewalk;

import net.weavemc.api.Hook;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Extend only the grounded ledge check in Entity.moveEntity. */
public final class LedgeHook extends Hook {
    private static final String ENTITY = "net/minecraft/entity/Entity";
    private static final String SAFE_WALK = "com/atw/safewalk/SafeWalk";

    public LedgeHook() {
        super(ENTITY);
    }

    @Override
    public void transform(ClassNode node, AssemblerConfig config) {
        for (MethodNode method : node.methods) {
            if (!method.name.equals("moveEntity") || !method.desc.equals("(DDD)V")) continue;
            VarInsnNode gate = null;
            for (AbstractInsnNode instruction : method.instructions) {
                if (instruction instanceof MethodInsnNode call && call.owner.equals(SAFE_WALK)) return;
                if (!(instruction instanceof FieldInsnNode field) || field.getOpcode() != Opcodes.GETFIELD
                        || !field.owner.equals(ENTITY) || !field.name.equals("onGround") || !field.desc.equals("Z")) continue;
                VarInsnNode read = ledgeRead(field);
                if (read == null) continue;
                if (gate != null) {
                    System.err.println("[Safe Walk] Ambiguous ledge check, skipping hook.");
                    return;
                }
                gate = read;
            }
            if (gate == null) break;
            // Stack already contains the original boolean. The second double argument
            // is vertical displacement, including takeoff before onGround is cleared.
            InsnList check = new InsnList();
            check.add(new VarInsnNode(Opcodes.ALOAD, 0));
            check.add(new VarInsnNode(Opcodes.DLOAD, 3));
            check.add(new MethodInsnNode(Opcodes.INVOKESTATIC, SAFE_WALK, "guardEdge",
                    "(ZLjava/lang/Object;D)Z", false));
            method.instructions.insert(gate, check);
            method.maxStack = Math.max(method.maxStack, 4);
            System.out.println("[Safe Walk] Grounded ledge check installed.");
            return;
        }
        System.err.println("[Safe Walk] Ledge check missing, skipping hook.");
    }

    // Follow the shared false branch of onGround && isSneaking() to the stored
    // flag. Only change its first read. The second read controls walking effects.
    private static VarInsnNode ledgeRead(FieldInsnNode ground) {
        if (!(next(ground) instanceof JumpInsnNode offGround) || offGround.getOpcode() != Opcodes.IFEQ
                || !(next(offGround) instanceof VarInsnNode self) || self.getOpcode() != Opcodes.ALOAD || self.var != 0
                || !(next(self) instanceof MethodInsnNode call) || call.getOpcode() != Opcodes.INVOKEVIRTUAL
                || !call.owner.equals(ENTITY) || !call.name.equals("isSneaking") || !call.desc.equals("()Z")
                || !(next(call) instanceof JumpInsnNode upright) || upright.getOpcode() != Opcodes.IFEQ
                || upright.label != offGround.label) return null;

        AbstractInsnNode zero = next(offGround.label);
        if (zero == null || zero.getOpcode() != Opcodes.ICONST_0
                || !(next(zero) instanceof VarInsnNode store) || store.getOpcode() != Opcodes.ISTORE
                || !(next(store) instanceof VarInsnNode read) || read.getOpcode() != Opcodes.ILOAD || read.var != store.var
                || !(next(read) instanceof JumpInsnNode skip) || skip.getOpcode() != Opcodes.IFEQ
                || !(next(skip) instanceof LdcInsnNode step) || !Double.valueOf(0.05).equals(step.cst)) return null;
        return read;
    }

    private static AbstractInsnNode next(AbstractInsnNode instruction) {
        AbstractInsnNode cursor = instruction.getNext();
        while (cursor != null && cursor.getOpcode() < 0) cursor = cursor.getNext();
        return cursor;
    }
}
