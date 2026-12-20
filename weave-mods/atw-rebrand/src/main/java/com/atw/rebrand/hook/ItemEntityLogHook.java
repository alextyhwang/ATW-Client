package com.atw.rebrand.hook;

import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/**
 * EntityItem.getEntityItem logs "Item entity N has no item?!" at ERROR every
 * time it is asked for an item whose metadata has not arrived yet. Hypixel
 * triggers this hundreds of times a minute, from the render path, building a
 * string and writing the log file each time. Remove only that log statement;
 * the stone placeholder it returns is unchanged.
 */
public final class ItemEntityLogHook extends Hook {
    private static final String LOGGER = "org/apache/logging/log4j/Logger";
    private static final String MESSAGE = " has no item?!";

    public ItemEntityLogHook() { super("net/minecraft/entity/item/EntityItem"); }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        for (MethodNode method : node.methods) {
            if (!"getEntityItem".equals(method.name) || !"()Lnet/minecraft/item/ItemStack;".equals(method.desc)) continue;
            AbstractInsnNode start = null;
            boolean sawMessage = false;
            for (AbstractInsnNode insn : method.instructions.toArray()) {
                if (insn.getOpcode() == Opcodes.GETSTATIC && ("L" + LOGGER + ";").equals(((FieldInsnNode) insn).desc)) {
                    start = insn;
                    sawMessage = false;
                } else if (start != null && insn instanceof LdcInsnNode && MESSAGE.equals(((LdcInsnNode) insn).cst)) {
                    sawMessage = true;
                } else if (start != null && sawMessage && isLoggerError(insn)) {
                    removeRange(method.instructions, start, insn);
                    cfg.computeFrames();
                    return;
                } else if (insn instanceof JumpInsnNode || insn instanceof TableSwitchInsnNode
                        || insn instanceof LookupSwitchInsnNode) {
                    start = null; // only remove straight-line code
                }
            }
        }
    }

    private static boolean isLoggerError(AbstractInsnNode insn) {
        if (insn.getOpcode() != Opcodes.INVOKEINTERFACE) return false;
        MethodInsnNode call = (MethodInsnNode) insn;
        return LOGGER.equals(call.owner) && "error".equals(call.name) && "(Ljava/lang/String;)V".equals(call.desc);
    }

    /** Remove [first, last]; labels and line numbers stay so nothing that references them breaks. */
    private static void removeRange(InsnList list, AbstractInsnNode first, AbstractInsnNode last) {
        AbstractInsnNode insn = first;
        while (true) {
            AbstractInsnNode next = insn.getNext();
            boolean done = insn == last;
            if (!(insn instanceof LabelNode) && !(insn instanceof LineNumberNode) && !(insn instanceof FrameNode)) {
                list.remove(insn);
            }
            if (done) return;
            insn = next;
        }
    }
}
