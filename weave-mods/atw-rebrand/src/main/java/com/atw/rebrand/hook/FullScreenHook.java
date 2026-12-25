package com.atw.rebrand.hook;

import static org.objectweb.asm.Opcodes.*;

import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.tree.*;

/**
 * On the way to full screen Minecraft first sets the new size, for which LWJGL throws the window away and makes
 * another, and then does the same again for full screen itself. The size alone is enough the first time.
 *
 * Then OptiFine sets the resolution the player chose. LWJGL throws the window away before it asks the system for it, so a refusal ended the game.
 *
 * And a game that starts in full screen asks first whether the player is there ({@link com.atw.rebrand.render.WindowMode#start}).
 */
public final class FullScreenHook extends Hook {
    /** Lunar moves it there from the default package. */
    public static final String OPTIFINE = "net/optifine/Config";

    public FullScreenHook() { super(CloseHook.GAME, OPTIFINE); }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        // This method is only ever called right before full screen is turned on.
        boolean optifine = node.name.equals(OPTIFINE);
        if (!optifine) for (MethodNode method : node.methods) if (method.name.equals("startGame"))
            for (AbstractInsnNode insn : method.instructions.toArray())
                if (insn.getOpcode() == INVOKEVIRTUAL && ((MethodInsnNode) insn).name.equals("toggleFullscreen"))
                    method.instructions.set(insn, new MethodInsnNode(INVOKESTATIC, "com/atw/rebrand/render/WindowMode", "start", "(L" + CloseHook.GAME + ";)V", false));
        for (MethodNode method : node.methods) if (method.name.equals(optifine ? "checkDisplayMode" : "updateDisplayMode") && method.desc.equals("()V"))
            for (AbstractInsnNode insn : method.instructions.toArray()) {
                if (insn.getOpcode() != INVOKESTATIC) continue;
                MethodInsnNode call = (MethodInsnNode) insn;
                if (!call.owner.equals("org/lwjgl/opengl/Display") || !call.name.equals("setDisplayMode")) continue;
                call.owner = "com/atw/rebrand/render/WindowMode";
                call.name = optifine ? "resolution" : "next";
            }
    }
}
