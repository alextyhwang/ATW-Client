package com.atw.feel.hook;

import net.weavemc.api.Hook;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Where Minecraft and OptiFine drop particles by distance and settings. */
public final class ParticleHook extends Hook {
    public ParticleHook() { super("net/minecraft/client/renderer/RenderGlobal"); }

    @Override public void transform(ClassNode node, AssemblerConfig config) {
        MethodNode spawn = Hooks.find(node, "spawnEntityFX", "(IZDDDDDD[I)Lnet/minecraft/client/particle/EntityFX;");
        if (spawn == null) return;
        for (AbstractInsnNode one : spawn.instructions.toArray())
            if (one instanceof MethodInsnNode && ((MethodInsnNode) one).name.equals("isPotionParticles")) spawn.instructions.insert(one, Hooks.call("Sparks", "potions", "(Z)Z"));
        InsnList first = new InsnList();
        first.add(new VarInsnNode(Opcodes.ILOAD, 2));
        first.add(Hooks.call("Sparks", "anywhere", "(Z)Z"));
        first.add(new VarInsnNode(Opcodes.ISTORE, 2));
        Hooks.first(spawn, first);
    }
}
