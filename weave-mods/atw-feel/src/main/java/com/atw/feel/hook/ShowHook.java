package com.atw.feel.hook;

import net.weavemc.api.Hook;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Leaves out the server's projectile while its picture flies ahead of it. */
public final class ShowHook extends Hook {
    public ShowHook() { super("net/minecraft/client/renderer/entity/RenderManager"); }

    @Override public void transform(ClassNode node, AssemblerConfig config) {
        MethodNode method = Hooks.find(node, "shouldRender", "(Lnet/minecraft/entity/Entity;Lnet/minecraft/client/renderer/culling/ICamera;DDD)Z");
        if (method == null) return;
        LabelNode on = new LabelNode();
        InsnList ask = Hooks.with(Hooks.call("Throws", "hidden", "(Lnet/minecraft/entity/Entity;)Z"), 1);
        ask.add(new JumpInsnNode(Opcodes.IFEQ, on));
        ask.add(new InsnNode(Opcodes.ICONST_0));
        ask.add(new InsnNode(Opcodes.IRETURN));
        ask.add(on);
        method.instructions.insert(ask);
        config.computeFrames();
    }
}
