package com.atw.feel.hook;

import net.weavemc.api.Hook;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** The server's answers to blocks and throws, on the game's own thread. */
public final class ServerHook extends Hook {
    private static final String SLOT = "Lnet/minecraft/network/play/server/S2FPacketSetSlot;", SPAWN = "Lnet/minecraft/network/play/server/S0EPacketSpawnObject;";
    public ServerHook() { super("net/minecraft/client/network/NetHandlerPlayClient"); }

    @Override public void transform(ClassNode node, AssemblerConfig config) {
        Hooks.last(Hooks.find(node, "handleSpawnObject", "(" + SPAWN + ")V"), Hooks.call("Throws", "spawned", "(" + SPAWN + ")V"), 1);
        MethodNode slot = Hooks.find(node, "handleSetSlot", "(" + SLOT + ")V");
        if (slot == null) return;
        for (AbstractInsnNode one : slot.instructions.toArray()) {
            if (!(one instanceof MethodInsnNode) || !((MethodInsnNode) one).name.equals("checkThreadAndEnqueue")) continue;
            LabelNode on = new LabelNode();
            InsnList ask = Hooks.with(Hooks.call("Count", "old", "(" + SLOT + ")Z"), 1);
            ask.add(new JumpInsnNode(Opcodes.IFEQ, on));
            ask.add(new InsnNode(Opcodes.RETURN));
            ask.add(on);
            slot.instructions.insert(one, ask);
            config.computeFrames();
            return;
        }
        System.err.println("[ATW Feel] handleSetSlot has changed, the block count stays as Minecraft has it.");
    }
}
