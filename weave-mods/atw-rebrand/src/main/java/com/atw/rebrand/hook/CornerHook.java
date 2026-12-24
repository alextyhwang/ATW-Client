package com.atw.rebrand.hook;

import static org.objectweb.asm.Opcodes.*;

import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.tree.*;

/** Lunar writes its version and its logo below Minecraft's own screens, such as the inventory. Nothing is there now, as in the newer versions (Patch.version). */
public final class CornerHook extends Hook {
    public CornerHook() { super("com/moonsworth/lunar/client/HIRRCHIIOIHCIOHCHHOHHHHHOCRIRI/HHCCHRHORCRIHRIIHRIICIHHCOOCHR/CHIRCOROIOHCCIIRRCCHOIHHHIOIOH"); }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        for (MethodNode method : node.methods) if (method.desc.endsWith(")V") && corner(method)) {
            method.instructions.clear();
            method.tryCatchBlocks.clear();
            method.localVariables = null;
            method.visitInsn(RETURN);
        }
    }

    private static boolean corner(MethodNode method) {
        for (AbstractInsnNode insn : method.instructions)
            if (insn instanceof InvokeDynamicInsnNode joined && joined.bsmArgs.length > 0 && "Version \u0001".equals(joined.bsmArgs[0])) return true;
        return false;
    }
}
