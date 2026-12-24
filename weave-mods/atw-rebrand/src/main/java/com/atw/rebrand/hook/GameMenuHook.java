package com.atw.rebrand.hook;

import static org.objectweb.asm.Opcodes.*;

import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.tree.*;

/** Escape in a world, and the game losing the focus: our window where Minecraft would open its menu. Without the skin Minecraft goes on with its own. */
public final class GameMenuHook extends Hook {
    private static final String MENU = "com/atw/rebrand/skin/GameMenu";

    public GameMenuHook() { super(CloseHook.GAME); }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        for (MethodNode method : node.methods) if (method.name.equals("displayInGameMenu") && method.desc.equals("()V")) {
            LabelNode original = new LabelNode();
            InsnList code = new InsnList();
            code.add(new MethodInsnNode(INVOKESTATIC, MENU, "open", "()Z", false));
            code.add(new JumpInsnNode(IFEQ, original));
            code.add(new InsnNode(RETURN));
            code.add(original);
            method.instructions.insert(code);
            cfg.computeFrames();
            return;
        }
        com.atw.rebrand.ATWRebrand.log("Escape keeps the game's own menu: it opens another way here.");
    }
}
