package com.atw.renderboost.hook;

import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Three parts of a tick ask Later whether they come in a frame after it, all of them or none in each class. */
public final class LaterHook extends Hook implements Opcodes {
    static final String WORLD = "net/minecraft/client/multiplayer/WorldClient", CHUNKS = "net/minecraft/client/multiplayer/ChunkProviderClient";
    private static final String OURS = "com/atw/renderboost/tick/Later";

    public LaterHook() { super(WORLD, CHUNKS); }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        if (node.name.equals(WORLD) ? world(node) : chunks(node)) cfg.computeFrames();
        else System.out.println("[ATW Render Boost] A tick's work stays in it: another " + node.name.substring(node.name.lastIndexOf('/') + 1));
    }

    static boolean world(ClassNode node) {
        MethodNode light = only(node, "updateBlocks", "()V"), random = only(node, "doVoidFogParticles", "(III)V");
        if (light == null || random == null) return false;
        InsnList first = new InsnList();
        first.add(new VarInsnNode(ALOAD, 0));
        first.add(new InsnNode(ICONST_1));
        ask(light, first, "put", "(L" + WORLD + ";I)Z");
        first = new InsnList();
        first.add(new VarInsnNode(ALOAD, 0));
        for (int i = 1; i <= 3; i++) first.add(new VarInsnNode(ILOAD, i));
        ask(random, first, "random", "(L" + WORLD + ";III)Z");
        return true;
    }

    /** It says no in the end, whatever it did: on the client nothing is ever queued. */
    static boolean chunks(ClassNode node) {
        MethodNode round = only(node, "unloadQueuedChunks", "()Z");
        if (round == null) return false;
        for (AbstractInsnNode insn : round.instructions) if (insn.getOpcode() == IRETURN && HookSupport.back(insn).getOpcode() != ICONST_0) return false;
        ask(round, new InsnList(), "chunks", "()Z");
        return true;
    }

    private static void ask(MethodNode method, InsnList first, String name, String desc) {
        LabelNode now = new LabelNode();
        first.add(new MethodInsnNode(INVOKESTATIC, OURS, name, desc, false));
        first.add(new JumpInsnNode(IFEQ, now));
        if (method.desc.endsWith("Z")) first.add(new InsnNode(ICONST_0));
        first.add(new InsnNode(method.desc.endsWith("Z") ? IRETURN : RETURN));
        first.add(now);
        method.instructions.insert(first);
        method.maxStack = Math.max(method.maxStack, 4);
    }

    private static MethodNode only(ClassNode node, String name, String desc) {
        MethodNode found = null;
        for (MethodNode method : node.methods) if (NameParseHookStage.logicalName(method.name).equals(name) && method.desc.equals(desc)) {
            if (found != null) return null;
            found = method;
        }
        if (found != null) for (AbstractInsnNode insn : found.instructions) if (insn instanceof MethodInsnNode && ((MethodInsnNode) insn).owner.equals(OURS)) return null;
        return found;
    }
}
