package com.atw.renderboost.hook;

import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Heads, hearts and pings of the player list go through ListIcons, all of them or none. */
public final class ListHook extends Hook implements Opcodes {
    static final String LIST = "net/minecraft/client/gui/GuiPlayerTabOverlay", OURS = "com/atw/renderboost/hud/ListIcons";
    private static final String GUI = "net/minecraft/client/gui/Gui", TEXTURES = "net/minecraft/client/renderer/texture/TextureManager", BIND = "(Lnet/minecraft/util/ResourceLocation;)V", HEAD = "(IIFFIIIIFF)V";

    public ListHook() { super(LIST); }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        if (!change(node)) System.out.println("[ATW Render Boost] The player list's icons are drawn as before: another GuiPlayerTabOverlay");
    }

    static boolean change(ClassNode node) {
        MethodNode list = method(node, "renderPlayerlist"), ping = method(node, "drawPing"), score = method(node, "drawScoreboardValues");
        if (list == null || ping == null || score == null) return false;
        if (count(list, "drawScaledCustomSizeModalRect", HEAD) != 2 || count(list, "bindTexture", BIND) != 1 || count(list, "drawTexturedModalRect", null) != 0) return false;
        if (count(ping, "drawTexturedModalRect", "(IIIIII)V") != 1 || count(ping, "bindTexture", BIND) != 1 || count(ping, "drawTexturedModalRect", null) != 1) return false;
        if (count(score, "drawTexturedModalRect", "(FFIIII)V") != 6 || count(score, "bindTexture", BIND) != 1 || count(score, "drawTexturedModalRect", null) != 6) return false;
        String game = null;
        for (FieldNode field : node.fields) if (field.desc.equals("Lnet/minecraft/client/Minecraft;")) game = field.name;
        if (game == null) return false;
        for (MethodNode method : new MethodNode[]{list, ping, score}) for (AbstractInsnNode insn : method.instructions.toArray()) {
            if (!(insn instanceof MethodInsnNode)) continue;
            MethodInsnNode call = (MethodInsnNode) insn;
            if (call.name.equals("bindTexture") && call.desc.equals(BIND)) ours(call, "bind", "(L" + TEXTURES + ";" + BIND.substring(1));
            else if (call.name.equals("drawScaledCustomSizeModalRect")) ours(call, "head", HEAD);
            else if (call.name.equals("drawTexturedModalRect")) {
                method.instructions.insertBefore(call, new VarInsnNode(ALOAD, 0));
                method.instructions.insertBefore(call, new FieldInsnNode(GETFIELD, LIST, "zLevel", "F"));
                ours(call, "icon", "(L" + GUI + ";" + call.desc.substring(1, call.desc.indexOf(')')) + "F)V");
                method.maxStack += 1;
            }
        }
        for (MethodNode method : node.methods) {
            for (AbstractInsnNode insn : method.instructions) if (insn.getOpcode() == INVOKESTATIC && ((MethodInsnNode) insn).name.equals("drawRect") && ((MethodInsnNode) insn).desc.equals("(IIIII)V")) ours((MethodInsnNode) insn, "rect", "(IIIII)V");
            if (method.name.endsWith("onDrawString") && method.desc.equals("(Lnet/minecraft/client/gui/FontRenderer;Ljava/lang/String;FFI)I")) {
                InsnList text = new InsnList();
                text.add(new VarInsnNode(FLOAD, 3));
                text.add(new VarInsnNode(FLOAD, 4));
                text.add(new MethodInsnNode(INVOKESTATIC, OURS, "text", "(FF)V", false));
                method.instructions.insert(text);
                method.maxStack = Math.max(method.maxStack, 2);
            }
        }
        // Lunar takes its own size and place back in what it calls at the end.
        AbstractInsnNode last = null;
        for (AbstractInsnNode insn : list.instructions) if (insn instanceof MethodInsnNode && ((MethodInsnNode) insn).name.endsWith("render$return")) last = insn;
        if (last != null) list.instructions.insertBefore(last, end(game));
        for (AbstractInsnNode insn : list.instructions.toArray()) if (insn.getOpcode() == RETURN) list.instructions.insertBefore(insn, end(game));
        list.instructions.insert(new MethodInsnNode(INVOKESTATIC, OURS, "begin", "()V", false));
        list.maxStack += 1;
        return true;
    }

    private static InsnList end(String game) {
        InsnList all = new InsnList();
        all.add(new VarInsnNode(ALOAD, 0));
        all.add(new FieldInsnNode(GETFIELD, LIST, game, "Lnet/minecraft/client/Minecraft;"));
        all.add(new MethodInsnNode(INVOKEVIRTUAL, "net/minecraft/client/Minecraft", "getTextureManager", "()L" + TEXTURES + ";", false));
        all.add(new MethodInsnNode(INVOKESTATIC, OURS, "end", "(L" + TEXTURES + ";)V", false));
        return all;
    }

    private static void ours(MethodInsnNode call, String name, String desc) {
        call.setOpcode(INVOKESTATIC);
        call.owner = OURS;
        call.name = name;
        call.desc = desc;
        call.itf = false;
    }

    private static MethodNode method(ClassNode node, String name) {
        MethodNode found = null;
        for (MethodNode method : node.methods) if (NameParseHookStage.logicalName(method.name).equals(name)) {
            if (found != null) return null;
            found = method;
        }
        return found;
    }

    private static int count(MethodNode method, String name, String desc) {
        int count = 0;
        for (AbstractInsnNode insn : method.instructions) if (insn instanceof MethodInsnNode && ((MethodInsnNode) insn).name.equals(name) && (desc == null || ((MethodInsnNode) insn).desc.equals(desc))) count++;
        return count;
    }
}
