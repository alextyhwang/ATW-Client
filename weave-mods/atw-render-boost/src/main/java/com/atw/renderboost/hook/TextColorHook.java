package com.atw.renderboost.hook;

import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Puts TextColor in the place of Lunar's one question for OpenGL's color, in its method for a line of text. Found by its shape: it asks for 2816 there and nowhere else. */
public final class TextColorHook extends Hook implements Opcodes {
    private static final String FONT = "net/minecraft/client/gui/FontRenderer", FLOATS = "Ljava/nio/FloatBuffer;";
    /** In the order the font hands them to OpenGL. Its second one is called blue and holds the green. */
    private static final String[] PARTS = {"red", "blue", "green", "alpha"};

    public TextColorHook() { super(FONT); }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        System.out.println("[ATW Render Boost] " + (change(node) ? "Text knows its color" : "Lunar's text is another one than expected, so it asks for its color as before"));
    }

    static boolean change(ClassNode node) {
        for (String part : PARTS) if (node.fields.stream().noneMatch(field -> field.name.equals(part) && field.desc.equals("F"))) return false;
        // While hooks run, Weave has put a word before the names of what Lunar added.
        MethodNode text = null;
        MethodInsnNode question = null;
        for (MethodNode method : node.methods) for (AbstractInsnNode insn : method.instructions) {
            if (!(insn instanceof MethodInsnNode) || !((MethodInsnNode) insn).name.equals("glGetFloat") || !((MethodInsnNode) insn).desc.equals("(I" + FLOATS + ")V")) continue;
            AbstractInsnNode buffer = insn.getPrevious(), number = buffer == null ? null : buffer.getPrevious();
            if (question != null || !NameParseHookStage.logicalName(method.name).equals("renderStringAtPos") || !method.desc.equals("(Ljava/lang/String;ZI)V") || (method.access & ACC_STATIC) != 0
                    || buffer.getOpcode() != GETSTATIC || !((FieldInsnNode) buffer).desc.equals(FLOATS) || !(number instanceof IntInsnNode) || ((IntInsnNode) number).operand != 2816) return false;
            text = method;
            question = (MethodInsnNode) insn;
        }
        if (question == null) return false;
        InsnList color = new InsnList();
        for (String part : PARTS) {
            color.add(new VarInsnNode(ALOAD, 0));
            color.add(new FieldInsnNode(GETFIELD, node.name, part, "F"));
        }
        text.instructions.insertBefore(question, color);
        question.owner = "com/atw/renderboost/TextColor";
        question.name = "read";
        question.desc = "(I" + FLOATS + "FFFF)V";
        text.maxStack = Math.max(text.maxStack, 7);
        return true;
    }
}
