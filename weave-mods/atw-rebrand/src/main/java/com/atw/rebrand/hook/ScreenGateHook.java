package com.atw.rebrand.hook;

import static org.objectweb.asm.Opcodes.*;

import com.atw.rebrand.ATWRebrand;
import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

/** Every screen about to open passes {@link com.atw.rebrand.skin.Gate}, and Lunar's messages in the corner are never added. */
public final class ScreenGateHook extends Hook {
    private static final String GAME = "net/minecraft/client/Minecraft", SCREEN = "net/minecraft/client/gui/GuiScreen";

    public ScreenGateHook() { super(GAME, LunarNames.MESSAGES); }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        if (node.name.equals(GAME) ? gate(node) : silent(node)) cfg.computeFrames();
        else ATWRebrand.log("Lunar's screens or messages are not where they were: " + node.name);
    }

    private static boolean gate(ClassNode node) {
        for (MethodNode method : node.methods) if (method.name.equals("displayGuiScreen") && method.desc.equals("(L" + SCREEN + ";)V")) {
            InsnList code = new InsnList();
            code.add(new VarInsnNode(ALOAD, 1));
            code.add(new MethodInsnNode(INVOKESTATIC, "com/atw/rebrand/skin/Gate", "instead", "(L" + SCREEN + ";)L" + SCREEN + ";", false));
            code.add(new VarInsnNode(ASTORE, 1));
            method.instructions.insert(code);
            return true;
        }
        return false;
    }

    /** The one method that adds a message gives it back instead; those about friends would also play a sound. */
    static boolean silent(ClassNode node) {
        int added = 0;
        for (MethodNode method : node.methods) {
            Type[] given = Type.getArgumentTypes(method.desc);
            if ((method.access & ACC_STATIC) != 0 || method.name.startsWith("<") || given.length == 0) continue;
            boolean adds = given.length == 1 && given[0].getSort() == Type.OBJECT && given[0].equals(Type.getReturnType(method.desc));
            boolean plays = method.desc.endsWith(")V") && java.util.Arrays.stream(method.instructions.toArray()).anyMatch(insn -> insn.getOpcode() == GETSTATIC && ((FieldInsnNode) insn).owner.equals(node.name));
            if (!adds && !plays) continue;
            method.instructions.clear();
            method.tryCatchBlocks.clear();
            if (method.localVariables != null) method.localVariables.clear();
            if (adds) { method.instructions.add(new VarInsnNode(ALOAD, 1)); added++; }
            method.instructions.add(new InsnNode(adds ? ARETURN : RETURN));
        }
        return added == 1;
    }
}
