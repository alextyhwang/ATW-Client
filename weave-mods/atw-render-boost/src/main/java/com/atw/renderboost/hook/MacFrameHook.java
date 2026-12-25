package com.atw.renderboost.hook;

import com.atw.renderboost.MacOptions;
import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Asks {@link com.atw.renderboost.MacFrames} where LWJGL's window for the Mac has a plain "true". */
public final class MacFrameHook extends Hook {
    static final String WINDOW = "org/lwjgl/opengl/MacOSXDisplay";
    private static final String OURS = "com/atw/renderboost/MacFrames";

    public MacFrameHook() { super(WINDOW); }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        if (MacOptions.mac() && !change(node)) System.out.println("[ATW Render Boost] Window updates left as they are: another LWJGL");
    }

    static boolean change(ClassNode node) {
        MethodNode update = null, resized = null, made = null;
        for (MethodNode method : node.methods) {
            if (method.name.equals("update") && method.desc.equals("()V")) update = method;
            if (method.name.equals("wasResized") && method.desc.equals("()Z")) resized = method;
            if (method.name.equals("createWindow")) made = method;
        }
        if (update == null || resized == null || made == null) return false;
        AbstractInsnNode first = update.instructions.getFirst();
        while (first != null && first.getOpcode() < 0) first = first.getNext();
        if (first == null || first.getOpcode() != Opcodes.ICONST_1 || first.getNext() == null || first.getNext().getOpcode() != Opcodes.ISTORE) return false;
        update.instructions.set(first, call("update", "()Z"));
        for (AbstractInsnNode insn : resized.instructions.toArray()) if (insn.getOpcode() == Opcodes.IRETURN) resized.instructions.insertBefore(insn, call("resized", "(Z)Z"));
        made.instructions.insert(call("window", "()V"));
        return true;
    }

    private static MethodInsnNode call(String name, String desc) { return new MethodInsnNode(Opcodes.INVOKESTATIC, OURS, name, desc, false); }
}
