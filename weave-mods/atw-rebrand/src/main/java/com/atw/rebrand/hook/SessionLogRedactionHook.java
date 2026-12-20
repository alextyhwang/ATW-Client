package com.atw.rebrand.hook;

import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/**
 * Vanilla 1.8.9 logs "(Session ID is token:&lt;access token&gt;:&lt;uuid&gt;)" while
 * constructing Minecraft, which puts a live access token in latest.log. Replace
 * only that logged value; the session itself is untouched.
 */
public final class SessionLogRedactionHook extends Hook {
    static final String REDACTED = "<redacted by ATW>";
    private static final String SESSION = "net/minecraft/util/Session";
    private static final String PREFIX = "(Session ID is ";

    public SessionLogRedactionHook() { super("net/minecraft/client/Minecraft"); }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        for (MethodNode method : node.methods) {
            if (!"<init>".equals(method.name)) continue;
            boolean afterPrefix = false;
            for (AbstractInsnNode insn : method.instructions.toArray()) {
                if (insn instanceof LdcInsnNode && PREFIX.equals(((LdcInsnNode) insn).cst)) {
                    afterPrefix = true;
                } else if (afterPrefix && isGetSessionId(insn)) {
                    // Stack holds the Session; drop it and log a constant instead.
                    method.instructions.insertBefore(insn, new InsnNode(Opcodes.POP));
                    method.instructions.set(insn, new LdcInsnNode(REDACTED));
                    afterPrefix = false;
                } else if (insn instanceof MethodInsnNode && "toString".equals(((MethodInsnNode) insn).name)) {
                    afterPrefix = false;
                }
            }
        }
    }

    private static boolean isGetSessionId(AbstractInsnNode insn) {
        if (insn.getOpcode() != Opcodes.INVOKEVIRTUAL) return false;
        MethodInsnNode call = (MethodInsnNode) insn;
        return SESSION.equals(call.owner) && "getSessionID".equals(call.name) && "()Ljava/lang/String;".equals(call.desc);
    }
}
