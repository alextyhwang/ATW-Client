package com.atw.renderboost.hook;

import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Lets {@link com.atw.renderboost.terrain.RegionChoice} say whether OptiFine uses its Render Regions. With only one of the two places they stay as they are. */
public final class RegionChoiceHook extends Hook {
    static final String OPTION = "net/optifine/Config", PIECES = "net/minecraft/client/renderer/ViewFrustum";
    private static final String OURS = "com/atw/renderboost/terrain/RegionChoice";

    public RegionChoiceHook() { super(OPTION, PIECES); }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        if (!(OPTION.equals(node.name) ? option(node) : pieces(node))) System.out.println("[ATW Render Boost] Render Regions stay on with shader packs: " + node.name + " is another one");
    }

    static boolean option(ClassNode node) {
        boolean found = false;
        for (MethodNode method : node.methods) if (method.name.equals("isRenderRegions") && method.desc.equals("()Z"))
            for (AbstractInsnNode insn : method.instructions.toArray()) if (insn.getOpcode() == Opcodes.IRETURN) {
                method.instructions.insertBefore(insn, new MethodInsnNode(Opcodes.INVOKESTATIC, OURS, "regions", "(Z)Z", false));
                found = true;
            }
        return found;
    }

    static boolean pieces(ClassNode node) {
        for (MethodNode method : node.methods) {
            if (!method.name.equals("createRenderChunks") || !method.desc.equals("(Lnet/minecraft/client/renderer/chunk/IRenderChunkFactory;)V")) continue;
            method.instructions.insert(new MethodInsnNode(Opcodes.INVOKESTATIC, OURS, "anew", "()V", false));
            return true;
        }
        return false;
    }
}
