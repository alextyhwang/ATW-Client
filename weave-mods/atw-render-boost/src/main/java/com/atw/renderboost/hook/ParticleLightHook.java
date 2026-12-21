package com.atw.renderboost.hook;

import net.weavemc.api.Hook;
import org.objectweb.asm.tree.*;
import static org.objectweb.asm.Opcodes.*;

/** Retain each particle's own brightness logic and the unloaded-block check. */
public final class ParticleLightHook extends Hook {
    private static final String ENTITY = "net/minecraft/entity/Entity";
    private static final String EFFECT = "net/minecraft/client/particle/EffectRenderer";
    private static final String WORLD = "net/minecraft/world/World";
    private static final String LIGHT = "com/atw/renderboost/particle/ParticleLight";

    public ParticleLightHook() { super(ENTITY, EFFECT); }

    @Override public void transform(ClassNode node, AssemblerConfig config) {
        if (!"1".equals(System.getenv("ATW_PARTICLE_LIGHT"))) return;
        boolean active = patch(node);
        if (active) config.computeFrames();
        System.out.println("[ATW Render Boost] Light hook " + node.name + (active ? " ready" : " unavailable"));
    }

    static boolean patch(ClassNode node) {
        for (MethodNode method : node.methods) {
            if (EFFECT.equals(node.name) && "renderParticles".equals(method.name)
                    && "(Lnet/minecraft/entity/Entity;F)V".equals(method.desc) && !HookSupport.installed(method)) {
                HookSupport.scope(method, "lightBegin", "lightEnd");
                return true;
            }
            if (!ENTITY.equals(node.name) || !"getBrightnessForRender".equals(method.name)
                    || !"(F)I".equals(method.desc) || (method.access & ACC_STATIC) != 0) continue;
            MethodInsnNode light = null;
            for (AbstractInsnNode i : method.instructions.toArray()) {
                if (i.getOpcode() != INVOKEVIRTUAL) continue;
                MethodInsnNode call = (MethodInsnNode)i;
                if (WORLD.equals(call.owner) && "getCombinedLight".equals(call.name)
                        && "(Lnet/minecraft/util/BlockPos;I)I".equals(call.desc)) {
                    if (light != null) return false;
                    light = call;
                }
            }
            if (light == null) return false;
            method.instructions.insertBefore(light, new VarInsnNode(ALOAD, 0));
            method.instructions.set(light, new MethodInsnNode(INVOKESTATIC, LIGHT, "read",
                    "(L" + WORLD + ";Lnet/minecraft/util/BlockPos;ILjava/lang/Object;)I", false));
            method.maxStack++;
            return true;
        }
        return false;
    }
}
