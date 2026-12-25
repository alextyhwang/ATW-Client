package com.atw.renderboost.hook;

import net.weavemc.api.Hook;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Puts {@link com.atw.renderboost.load.Leaving} into the two places it is about. A class that looks different stays as it is. */
public final class LeavingHook extends Hook implements Opcodes {
    static final String SERVER = "net/minecraft/server/integrated/IntegratedServer", PLAYERS = "net/minecraft/server/management/PlayerProfileCache", OURS = "com/atw/renderboost/load/Leaving";

    public LeavingHook() { super(SERVER, PLAYERS); }

    @Override public void transform(ClassNode node, AssemblerConfig cfg) {
        System.out.println("[ATW Render Boost] " + (node.name.equals(SERVER) ? "Leaving a world" : "Known players") + (change(node) ? " cannot stand still" : " UNAVAILABLE"));
    }

    static boolean change(ClassNode node) {
        boolean server = node.name.equals(SERVER);
        for (MethodNode method : node.methods) {
            if (!method.name.equals(server ? "initiateShutdown" : "load") || !method.desc.equals("()V")) continue;
            MethodInsnNode found = null;
            for (AbstractInsnNode at = method.instructions.getFirst(); at != null; at = at.getNext()) {
                if (at.getOpcode() != INVOKESTATIC) continue;
                MethodInsnNode call = (MethodInsnNode) at;
                if (!call.owner.equals(server ? "com/google/common/util/concurrent/Futures" : "com/google/common/collect/Lists") || !call.name.equals(server ? "getUnchecked" : "reverse")) continue;
                if (found != null) return false;
                found = call;
            }
            if (found == null) return false;
            if (server) {
                method.instructions.insertBefore(found, new VarInsnNode(ALOAD, 0));
                method.instructions.set(found, new MethodInsnNode(INVOKESTATIC, OURS, "farewell", "(Ljava/util/concurrent/Future;Lnet/minecraft/server/MinecraftServer;)Ljava/lang/Object;", false));
                method.maxStack = Math.max(method.maxStack, 3);
            } else method.instructions.insertBefore(found, new MethodInsnNode(INVOKESTATIC, OURS, "known", "(Ljava/util/List;)Ljava/util/List;", false));
            return true;
        }
        return false;
    }
}
