package com.atw.renderboost.hook;

import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Armor, hearts, food and air go through StatIcons, all of them or none. */
public final class StatHook extends Hook implements Opcodes {
    static final String HUD = "net/minecraft/client/gui/GuiIngame", OURS = "com/atw/renderboost/hud/StatIcons";
    private static final String ICON = "(IIIIII)V";

    public StatHook() { super(HUD); }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        if (!change(node)) System.out.println("[ATW Render Boost] Hearts and food are drawn as before: another GuiIngame");
    }

    static boolean change(ClassNode node) {
        MethodNode stats = null;
        for (MethodNode method : node.methods) if (NameParseHookStage.logicalName(method.name).equals("renderPlayerStats")) {
            if (stats != null) return false;
            stats = method;
        }
        if (stats == null) return false;
        int icons = 0;
        for (AbstractInsnNode insn : stats.instructions) if (insn instanceof MethodInsnNode) {
            MethodInsnNode call = (MethodInsnNode) insn;
            if (call.owner.equals(OURS)) return false;
            // Another picture, color or matrix in between would hold for some of them only.
            if (call.owner.equals("net/minecraft/client/renderer/GlStateManager") || call.owner.startsWith("org/lwjgl/") || call.name.equals("bindTexture") || call.name.equals("drawRect") || call.name.startsWith("drawString")) return false;
            if (call.name.equals("drawTexturedModalRect")) { if (!call.desc.equals(ICON)) return false; icons++; }
        }
        if (icons == 0) return false;
        for (AbstractInsnNode insn : stats.instructions.toArray()) {
            // What Lunar does at the end may draw.
            if (insn.getOpcode() == RETURN || insn instanceof MethodInsnNode && ((MethodInsnNode) insn).name.endsWith("renderHealthBarEvent")) {
                stats.instructions.insertBefore(insn, new MethodInsnNode(INVOKESTATIC, OURS, "end", "()V", false));
            } else if (insn instanceof MethodInsnNode && ((MethodInsnNode) insn).name.equals("drawTexturedModalRect")) {
                MethodInsnNode call = (MethodInsnNode) insn;
                stats.instructions.insertBefore(call, new VarInsnNode(ALOAD, 0));
                stats.instructions.insertBefore(call, new FieldInsnNode(GETFIELD, HUD, "zLevel", "F"));
                call.setOpcode(INVOKESTATIC);
                call.owner = OURS;
                call.name = "icon";
                call.desc = "(Lnet/minecraft/client/gui/Gui;IIIIIIF)V";
                call.itf = false;
            }
        }
        stats.instructions.insert(new MethodInsnNode(INVOKESTATIC, OURS, "begin", "()V", false));
        stats.maxStack += 1;
        return true;
    }
}
