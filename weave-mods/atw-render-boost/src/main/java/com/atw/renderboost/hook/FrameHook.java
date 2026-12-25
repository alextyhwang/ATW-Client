package com.atw.renderboost.hook;

import net.weavemc.api.Hook;
import org.objectweb.asm.tree.*;

public final class FrameHook extends Hook {
    public FrameHook() { super("net/minecraft/client/Minecraft"); }
    @Override public void transform(ClassNode node, AssemblerConfig cfg) {
        boolean found = false;
        for (MethodNode m : node.methods) {
            if (m.name.equals("runGameLoop") && m.desc.equals("()V")) {
                found = true;
                if (!HookSupport.installed(m)) {
                    waits(m);
                    HookSupport.scope(m, "frameStart", "frameEnd");
                    cfg.computeFrames();
                }
            }
            if ((m.name.equals("refreshResources") || m.name.equals("shutdownMinecraftApplet"))
                    && m.desc.equals("()V") && !HookSupport.installed(m)) {
                m.instructions.insert(HookSupport.call("invalidate", "()V"));
            }
        }
        System.out.println("[ATW Render Boost] Frame hook " + (found ? "installed" : "UNAVAILABLE"));
    }

    /** Around the one place where the window is shown: that is where a limited frame waits. */
    static boolean waits(MethodNode method) {
        AbstractInsnNode shown = null;
        for (AbstractInsnNode insn : method.instructions.toArray()) if (insn instanceof MethodInsnNode && ((MethodInsnNode) insn).name.equals("updateDisplay") && ((MethodInsnNode) insn).desc.equals("()V")) {
            if (shown != null) return false;
            shown = insn;
        }
        if (shown == null) return false;
        // Its object lies on the stack already, which does not matter to us.
        method.instructions.insertBefore(shown, new MethodInsnNode(org.objectweb.asm.Opcodes.INVOKESTATIC, "com/atw/renderboost/load/SpareTime", "drawn", "()V", false));
        method.instructions.insert(shown, new MethodInsnNode(org.objectweb.asm.Opcodes.INVOKESTATIC, "com/atw/renderboost/load/SpareTime", "shown", "()V", false));
        return true;
    }
}
