package com.atw.rebrand.hook;

import static org.objectweb.asm.Opcodes.*;

import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.tree.*;

/** Restyles Minecraft's buttons. Sizes, clicks and slider dragging are untouched. */
public final class GuiButtonHook extends Hook {
    private static final String BUTTON = "net/minecraft/client/gui/GuiButton", SKIN = "com/atw/rebrand/skin/GameButtons";
    private static final String SLIDER = "net/minecraft/client/gui/GuiOptionSlider";
    private static final String DRAW_DESC = "(Lnet/minecraft/client/Minecraft;II)V";

    /** Minecraft's other sliders draw their handle with the same call. */
    private static final java.util.Set<String> SLIDERS = java.util.Set.of(SLIDER, "net/minecraft/client/gui/GuiScreenOptionsSounds$Button", "net/minecraft/client/gui/GuiSlider");

    public GuiButtonHook() { super(BUTTON, SLIDER, "net/minecraft/client/gui/GuiScreenOptionsSounds$Button", "net/minecraft/client/gui/GuiSlider"); }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        if (SLIDERS.contains(node.name)) {
            sliderHandle(node);
            return;
        }
        for (MethodNode method : node.methods) {
            if (!method.name.equals("drawButton") || !method.desc.equals(DRAW_DESC)) continue;
            LabelNode original = new LabelNode();
            InsnList code = new InsnList();
            load(code, "visible", "Z");
            code.add(new JumpInsnNode(IFEQ, original));
            // this.hovered = pointer inside, exactly as the original body computes it.
            LabelNode outside = new LabelNode(), decided = new LabelNode();
            code.add(new VarInsnNode(ALOAD, 0));
            edge(code, 2, "xPosition", null, IF_ICMPLT, outside);
            edge(code, 3, "yPosition", null, IF_ICMPLT, outside);
            edge(code, 2, "xPosition", "width", IF_ICMPGE, outside);
            edge(code, 3, "yPosition", "height", IF_ICMPGE, outside);
            code.add(new InsnNode(ICONST_1));
            code.add(new JumpInsnNode(GOTO, decided));
            code.add(outside);
            code.add(new InsnNode(ICONST_0));
            code.add(decided);
            code.add(new FieldInsnNode(PUTFIELD, BUTTON, "hovered", "Z"));
            code.add(new VarInsnNode(ALOAD, 0));
            load(code, "width", "I");
            load(code, "height", "I");
            load(code, "hovered", "Z");
            code.add(new MethodInsnNode(INVOKESTATIC, SKIN, "panel", "(L" + BUTTON + ";IIZ)Z", false));
            code.add(new JumpInsnNode(IFEQ, original));
            code.add(new VarInsnNode(ALOAD, 0));
            code.add(new VarInsnNode(ALOAD, 1));
            code.add(new VarInsnNode(ILOAD, 2));
            code.add(new VarInsnNode(ILOAD, 3));
            code.add(new MethodInsnNode(INVOKEVIRTUAL, BUTTON, "mouseDragged", DRAW_DESC, false));
            code.add(new VarInsnNode(ALOAD, 0));
            load(code, "width", "I");
            load(code, "height", "I");
            load(code, "hovered", "Z");
            code.add(new MethodInsnNode(INVOKESTATIC, SKIN, "label", "(L" + BUTTON + ";IIZ)V", false));
            code.add(new InsnNode(RETURN));
            code.add(original);
            method.instructions.insert(code);
            cfg.computeFrames();
        }
    }

    private static void sliderHandle(ClassNode node) {
        for (MethodNode method : node.methods) {
            if (!method.name.equals("mouseDragged")) continue;
            for (AbstractInsnNode insn : method.instructions.toArray())
                if (insn instanceof MethodInsnNode && ((MethodInsnNode) insn).name.equals("drawTexturedModalRect")
                        && ((MethodInsnNode) insn).desc.equals("(IIIIII)V"))
                    method.instructions.set(insn, new MethodInsnNode(INVOKESTATIC, SKIN, "handle", "(Ljava/lang/Object;IIIIII)V", false));
        }
    }

    private static void load(InsnList code, String field, String desc) {
        code.add(new VarInsnNode(ALOAD, 0));
        code.add(new FieldInsnNode(GETFIELD, BUTTON, field, desc));
    }

    private static void edge(InsnList code, int pointer, String start, String length, int jump, LabelNode outside) {
        code.add(new VarInsnNode(ILOAD, pointer));
        load(code, start, "I");
        if (length != null) {
            load(code, length, "I");
            code.add(new InsnNode(IADD));
        }
        code.add(new JumpInsnNode(jump, outside));
    }
}
