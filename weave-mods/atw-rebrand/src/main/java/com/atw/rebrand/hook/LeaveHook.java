package com.atw.rebrand.hook;

import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/**
 * Lunar holds the leaving of a world back and asks in a window of its own, when its setting "Smart disconnect" is on or friends play in the world.
 * Now it is just left. On newer versions com.atw.start.Patch does this.
 */
public final class LeaveHook extends Hook {
    static final String ASKS = "gui.smartDisconnect";

    public LeaveHook() { super(LunarNames.LEAVING); }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        for (MethodNode method : node.methods) {
            if (!method.desc.endsWith(")V") || !asks(method)) continue;
            method.instructions.clear();
            method.tryCatchBlocks.clear();
            if (method.localVariables != null) method.localVariables.clear();
            method.instructions.add(new InsnNode(Opcodes.RETURN));
        }
    }

    static boolean asks(MethodNode method) {
        for (AbstractInsnNode insn : method.instructions.toArray()) if (insn instanceof LdcInsnNode && ASKS.equals(((LdcInsnNode) insn).cst)) return true;
        return false;
    }
}
