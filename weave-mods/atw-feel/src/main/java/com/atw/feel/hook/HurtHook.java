package com.atw.feel.hook;

import net.weavemc.api.Hook;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** The server's word that somebody was hurt, and the swirls of a potion. */
public final class HurtHook extends Hook {
    public HurtHook() { super("net/minecraft/entity/EntityLivingBase"); }

    @Override public void transform(ClassNode node, AssemblerConfig config) {
        String living = "(Lnet/minecraft/entity/EntityLivingBase;)V";
        MethodNode potions = Hooks.find(node, "updatePotionEffects", "()V");
        Hooks.last(potions, Hooks.call("Sparks", "swirlsDone", living), 0);
        Hooks.first(potions, Hooks.with(Hooks.call("Sparks", "swirls", living), 0));
        MethodNode method = Hooks.find(node, "handleStatusUpdate", "(B)V");
        if (method == null) return;
        Hooks.last(method, Hooks.call("Hits", "hurtDone", living), 0);
        InsnList first = new InsnList();
        first.add(new VarInsnNode(Opcodes.ALOAD, 0));
        first.add(new VarInsnNode(Opcodes.ILOAD, 1));
        first.add(Hooks.call("Hits", "hurting", "(Lnet/minecraft/entity/EntityLivingBase;B)V"));
        method.instructions.insert(first);
    }
}
