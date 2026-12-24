package com.atw.rebrand.hook;

import static org.objectweb.asm.Opcodes.*;

import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.tree.*;

/**
 * After giving a window its icon LWJGL waits until Windows has asked for it, up to half a second, and the game makes its window twice while it starts.
 * The taskbar asks at once or not at all: the icon is there either way, because the window was told.
 */
public final class IconHook extends Hook {
    static final long LWJGL = 500_000_000L, OURS = 60_000_000L;

    public IconHook() { super("org/lwjgl/opengl/WindowsDisplay"); }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        for (MethodNode method : node.methods) if (method.name.equals("setIcon") && method.desc.equals("([Ljava/nio/ByteBuffer;)I"))
            for (AbstractInsnNode insn : method.instructions.toArray())
                if (insn instanceof LdcInsnNode constant && constant.cst.equals(LWJGL)) constant.cst = OURS;
    }
}
