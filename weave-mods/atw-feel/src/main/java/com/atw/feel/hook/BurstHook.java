package com.atw.feel.hook;

import net.weavemc.api.Hook;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** The bursts of crit and sharpness particles. */
public final class BurstHook extends Hook {
    private static final String EMITTER = "net/minecraft/client/particle/EntityParticleEmitter", TYPE = "Lnet/minecraft/util/EnumParticleTypes;";
    public BurstHook() { super(EMITTER); }

    @Override public void transform(ClassNode node, AssemblerConfig config) {
        MethodNode update = Hooks.find(node, "onUpdate", "()V");
        Hooks.last(update, Hooks.call("Sparks", "burstDone", "()V"));
        InsnList first = new InsnList();
        first.add(new VarInsnNode(Opcodes.ALOAD, 0));
        first.add(new FieldInsnNode(Opcodes.GETFIELD, EMITTER, "particleTypes", TYPE));
        first.add(Hooks.call("Sparks", "burst", "(" + TYPE + ")V"));
        Hooks.first(update, first);
    }
}
