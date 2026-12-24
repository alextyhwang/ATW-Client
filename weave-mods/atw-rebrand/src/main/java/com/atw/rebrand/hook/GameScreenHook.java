package com.atw.rebrand.hook;

import static org.objectweb.asm.Opcodes.*;

import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.tree.*;

/** The game menu, and the background behind Minecraft's own screens. */
public final class GameScreenHook extends Hook {
    private static final String GUI = "net/minecraft/client/gui/", PAUSE = GUI + "GuiIngameMenu", LIST = GUI + "GuiSlot", BUTTONS = "com/atw/rebrand/skin/GameButtons", MENU = "com/atw/rebrand/skin/PauseMenu", PACKS = "com/atw/rebrand/skin/PacksPage";

    public GameScreenHook() {
        super(PAUSE, LIST, GUI + "GuiOptions", GUI + "GuiVideoSettings", GUI + "GuiControls", GUI + "GuiLanguage", GUI + "GuiCustomizeSkin", GUI + "GuiScreenOptionsSounds",
                GUI + "GuiSelectWorld", GUI + "GuiCreateWorld", GUI + "GuiRenameWorld", GUI + "GuiMultiplayer", GUI + "GuiScreenAddServer", GUI + "GuiScreenServerList",
                GUI + "GuiScreenResourcePacks", GUI + "GuiYesNo", GUI + "GuiShareToLan", GUI + "GuiDisconnected", GUI + "GuiDownloadTerrain",
                "net/minecraft/client/multiplayer/GuiConnecting", "net/minecraft/client/gui/stream/GuiStreamOptions", "net/minecraft/client/gui/achievement/GuiStats");
    }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        if (node.name.equals(LIST)) { list(node, cfg); return; }
        for (MethodNode method : node.methods) {
            if (node.name.equals(PAUSE) && method.name.equals("drawScreen") && method.desc.equals("(IIF)V")) {
                InsnList code = new InsnList();
                code.add(new VarInsnNode(ALOAD, 0));
                code.add(new VarInsnNode(ALOAD, 0));
                code.add(new FieldInsnNode(GETFIELD, PAUSE, "buttonList", "Ljava/util/List;"));
                returnIf(method, code, MENU, "draw", "(L" + GUI + "GuiScreen;Ljava/util/List;)Z");
                cfg.computeFrames();
            } else if (node.name.equals(PAUSE) && method.name.equals("actionPerformed")) {
                InsnList code = new InsnList();
                code.add(new VarInsnNode(ALOAD, 1));
                returnIf(method, code, MENU, "pressed", "(L" + GUI + "GuiButton;)Z");
                cfg.computeFrames();
            }
            if (node.name.equals(GUI + "GuiOptions") && method.name.equals("actionPerformed")) {
                InsnList code = new InsnList();
                code.add(new VarInsnNode(ALOAD, 1));
                returnIf(method, code, PACKS, "pressed", "(L" + GUI + "GuiButton;)Z");
                cfg.computeFrames();
            }
            for (AbstractInsnNode insn : method.instructions.toArray()) {
                if (insn.getOpcode() != INVOKEVIRTUAL) continue;
                MethodInsnNode call = (MethodInsnNode) insn;
                if (call.name.equals("drawDefaultBackground") && call.desc.equals("()V"))
                    method.instructions.set(insn, new MethodInsnNode(INVOKESTATIC, BUTTONS, "background", "(L" + GUI + "GuiScreen;)V", false));
                else if (node.name.equals(GUI + "GuiVideoSettings") && call.name.equals("drawString") && call.desc.equals("(L" + GUI + "FontRenderer;Ljava/lang/String;III)V"))
                    method.instructions.set(insn, new MethodInsnNode(INVOKESTATIC, BUTTONS, "corner", "(L" + GUI + "Gui;L" + GUI + "FontRenderer;Ljava/lang/String;III)V", false));
                else if (call.name.equals("drawBackground") && call.desc.equals("(I)V"))
                    method.instructions.set(insn, new MethodInsnNode(INVOKESTATIC, BUTTONS, "background", "(L" + GUI + "GuiScreen;I)V", false));
            }
        }
    }

    /** World, server, language and key lists: the menu's background instead of dirt. */
    private static void list(ClassNode node, AssemblerConfig cfg) {
        scroll(node);
        MethodInsnNode fill = null;
        MethodNode edge = null;
        for (MethodNode method : node.methods) {
            if (method.name.equals("overlayBackground") && method.desc.equals("(IIII)V")) { edge = method; continue; }
            // OptiFine moves this part out of drawScreen into a method of its own.
            boolean dirt = false;
            for (AbstractInsnNode insn : method.instructions.toArray()) {
                if (insn.getOpcode() == GETSTATIC && ((FieldInsnNode) insn).name.equals("optionsBackground")) dirt = true;
                if (dirt && fill == null && insn.getOpcode() == INVOKEVIRTUAL && ((MethodInsnNode) insn).owner.endsWith("/Tessellator") && ((MethodInsnNode) insn).name.equals("draw")) {
                    fill = (MethodInsnNode) insn;
                    method.instructions.insertBefore(fill, sides("left", "right", "top", "bottom"));
                }
            }
        }
        if (fill == null || edge == null) { com.atw.rebrand.ATWRebrand.log("Lists keep the game's background: " + (fill == null ? "no fill" : "no edges")); return; }
        fill.setOpcode(INVOKESTATIC);
        fill.owner = BUTTONS;
        fill.name = "listBackground";
        fill.desc = "(Lnet/minecraft/client/renderer/Tessellator;IIII)V";
        InsnList code = sides("left", "right");
        LabelNode original = new LabelNode();
        code.add(new VarInsnNode(ILOAD, 1));
        code.add(new VarInsnNode(ILOAD, 2));
        code.add(new MethodInsnNode(INVOKESTATIC, BUTTONS, "listEdge", "(IIII)Z", false));
        code.add(new JumpInsnNode(IFEQ, original));
        code.add(new InsnNode(RETURN));
        code.add(original);
        edge.instructions.insert(code);
        cfg.computeFrames();
    }

    /** The game moves its lists by half a row for each of twenty looks at the wheel a second. Every frame asks instead, and rows stand on whole pixels between two units. */
    private static void scroll(ClassNode node) {
        String turns = "com/atw/rebrand/skin/Turns";
        MethodNode draw = null;
        MethodInsnNode wheel = null;
        for (MethodNode method : node.methods) {
            if (method.name.equals("drawScreen") && method.desc.equals("(IIF)V")) draw = method;
            for (AbstractInsnNode insn : method.instructions.toArray())
                if (insn.getOpcode() == INVOKESTATIC && ((MethodInsnNode) insn).name.equals("getEventDWheel")) wheel = (MethodInsnNode) insn;
        }
        if (draw == null || wheel == null) { com.atw.rebrand.ATWRebrand.log("Lists keep the game's way of scrolling."); return; }
        wheel.owner = turns;
        wheel.name = "none";
        for (AbstractInsnNode insn : draw.instructions.toArray()) {
            if (insn.getOpcode() != INVOKEVIRTUAL || !((MethodInsnNode) insn).name.equals("drawSelectionBox")) continue;
            InsnList before = at();
            before.add(new MethodInsnNode(INVOKESTATIC, turns, "shift", "(F)V", false));
            draw.instructions.insertBefore(insn, before);
            draw.instructions.insert(insn, new MethodInsnNode(INVOKESTATIC, turns, "back", "()V", false));
        }
        InsnList code = new InsnList();
        code.add(new VarInsnNode(ALOAD, 0));
        code.add(new VarInsnNode(ALOAD, 0));
        code.add(at());
        code.add(new VarInsnNode(ALOAD, 0));
        code.add(new FieldInsnNode(GETFIELD, LIST, "slotHeight", "I"));
        code.add(new VarInsnNode(ALOAD, 0));
        code.add(new VarInsnNode(ALOAD, 0));
        code.add(new FieldInsnNode(GETFIELD, LIST, "mouseY", "I"));
        code.add(new MethodInsnNode(INVOKEVIRTUAL, LIST, "isMouseYWithinSlotBounds", "(I)Z", false));
        code.add(new MethodInsnNode(INVOKESTATIC, turns, "list", "(Ljava/lang/Object;FIZ)F", false));
        code.add(new FieldInsnNode(PUTFIELD, LIST, "amountScrolled", "F"));
        draw.instructions.insert(code);
    }

    private static InsnList at() {
        InsnList code = new InsnList();
        code.add(new VarInsnNode(ALOAD, 0));
        code.add(new FieldInsnNode(GETFIELD, LIST, "amountScrolled", "F"));
        return code;
    }

    private static InsnList sides(String... names) {
        InsnList code = new InsnList();
        for (String name : names) {
            code.add(new VarInsnNode(ALOAD, 0));
            code.add(new FieldInsnNode(GETFIELD, LIST, name, "I"));
        }
        return code;
    }

    private static void returnIf(MethodNode method, InsnList code, String owner, String call, String desc) {
        LabelNode original = new LabelNode();
        code.add(new MethodInsnNode(INVOKESTATIC, owner, call, desc, false));
        code.add(new JumpInsnNode(IFEQ, original));
        code.add(new InsnNode(RETURN));
        code.add(original);
        method.instructions.insert(code);
    }
}
