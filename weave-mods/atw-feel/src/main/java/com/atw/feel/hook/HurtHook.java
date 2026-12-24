package com.atw.feel.hook;

import net.weavemc.api.Hook;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** The server's word that somebody was hurt. */
public final class HurtHook extends Hook {
    public HurtHook() { super("net/minecraft/entity/EntityLivingBase"); }

    @Override public void transform(ClassNode node, AssemblerConfig config) {
        MethodNode method = Hooks.find(node, "handleStatusUpdate", "(B)V");
        if (method == null) return;
        Hooks.last(method, Hooks.call("Hits", "hurtDone", "(Lnet/minecraft/entity/EntityLivingBase;)V"), 0);
        InsnList first = new InsnList();
        first.add(new VarInsnNode(Opcodes.ALOAD, 0));
        first.add(new VarInsnNode(Opcodes.ILOAD, 1));
        first.add(Hooks.call("Hits", "hurting", "(Lnet/minecraft/entity/EntityLivingBase;B)V"));
        method.instructions.insert(first);
    }
}
