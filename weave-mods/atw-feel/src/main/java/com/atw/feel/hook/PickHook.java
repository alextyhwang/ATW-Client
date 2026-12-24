package com.atw.feel.hook;

import net.weavemc.api.Hook;
import org.objectweb.asm.tree.*;

/** Remembers whom each frame has under the crosshair. */
public final class PickHook extends Hook {
    private static final String RENDERER = "net/minecraft/client/renderer/EntityRenderer";
    public PickHook() { super(RENDERER); }

    @Override public void transform(ClassNode node, AssemblerConfig config) {
        for (MethodNode method : node.methods) for (AbstractInsnNode one : method.instructions.toArray())
            if (one instanceof MethodInsnNode && ((MethodInsnNode) one).owner.equals(RENDERER) && ((MethodInsnNode) one).name.equals("getMouseOver"))
                method.instructions.insert(one, Hooks.call("Press", "frame", "()V"));
    }
}
