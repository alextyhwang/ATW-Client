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
            MethodInsnNode gate = null;
            for (AbstractInsnNode instruction : method.instructions) {
                if (!(instruction instanceof MethodInsnNode call)) continue;
                if (call.owner.equals(SAFE_WALK)) return;
                if (call.getOpcode() == Opcodes.INVOKEVIRTUAL && call.owner.equals(ENTITY)
                        && call.name.equals("isSneaking") && call.desc.equals("()Z")
                        && isLedgeCheck(call)) {
                    if (gate != null) {
                        System.err.println("[Safe Walk] Ambiguous ledge check, skipping hook.");
                        return;
                    }
                    gate = call;
                }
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

    private static boolean isLedgeCheck(MethodInsnNode call) {
        AbstractInsnNode receiver = previous(call);
        if (!(receiver instanceof VarInsnNode load) || load.getOpcode() != Opcodes.ALOAD || load.var != 0)
            return false;
        AbstractInsnNode branch = previous(receiver);
        if (!(branch instanceof JumpInsnNode) || branch.getOpcode() != Opcodes.IFEQ) return false;
        return previous(branch) instanceof FieldInsnNode field && field.getOpcode() == Opcodes.GETFIELD
                && field.owner.equals(ENTITY) && field.name.equals("onGround") && field.desc.equals("Z");
    }

    private static AbstractInsnNode previous(AbstractInsnNode instruction) {
        AbstractInsnNode cursor = instruction.getPrevious();
        while (cursor != null && cursor.getOpcode() < 0) cursor = cursor.getPrevious();
        return cursor;
    }
}
