package com.atw.rebrand.hook;

import static org.objectweb.asm.Opcodes.*;

import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.tree.*;

/**
 * The mark of a player's client after the name, above heads and in the player list (marks/NameMarks), in the place of Lunar's icon.
 * Lunar keeps a table of the players it has an icon for; everywhere it looks there, it finds nobody, and we learn the table.
 */
public final class MarkHook extends Hook {
    static final String LIVING = "net/minecraft/client/renderer/entity/RendererLivingEntity", LIST = "net/minecraft/client/gui/GuiPlayerTabOverlay", FONT = "net/minecraft/client/gui/FontRenderer";
    private static final String MARKS = "com/atw/rebrand/marks/NameMarks", TEXT = "net/kyori/adventure/text/TextComponent", INFO = "net/minecraft/client/network/NetworkPlayerInfo", PLACE = "Lnet/minecraft/util/ResourceLocation;";

    public MarkHook() { super(LIVING, LIST, FONT, LunarNames.LIST_MOD, LunarNames.SECOND_LABEL); }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        for (MethodNode method : node.methods) {
            if (node.name.equals(FONT)) font(method);
            else theirs(method);
            if (node.name.equals(LIVING) && method.name.endsWith("impl$drawLabel") && method.desc.equals("(Lnet/minecraft/entity/EntityLivingBase;L" + TEXT + ";DDDZ)D")) {
                InsnList ours = new InsnList();
                ours.add(new VarInsnNode(ALOAD, 2));
                ours.add(new VarInsnNode(ALOAD, 1));
                ours.add(new VarInsnNode(ILOAD, 9));
                ours.add(call("label", "(Ljava/lang/Object;Lnet/minecraft/entity/Entity;Z)Ljava/lang/Object;"));
                ours.add(new TypeInsnNode(CHECKCAST, TEXT));
                ours.add(new VarInsnNode(ASTORE, 2));
                method.instructions.insert(ours);
            }
            if (node.name.equals(LIST) && method.name.equals("getPlayerName") && method.desc.equals("(L" + INFO + ";)Ljava/lang/String;")) before(method, ARETURN, 1, "listed", "(Ljava/lang/String;L" + INFO + ";)Ljava/lang/String;", ALOAD);
        }
    }

    private static MethodInsnNode call(String name, String desc) { return new MethodInsnNode(INVOKESTATIC, MARKS, name, desc, false); }

    private static void before(MethodNode method, int end, int argument, String name, String desc, int load) {
        for (AbstractInsnNode insn : method.instructions.toArray()) if (insn.getOpcode() == end) {
            method.instructions.insertBefore(insn, new VarInsnNode(load, argument));
            method.instructions.insertBefore(insn, call(name, desc));
        }
    }

    /** Only the table whose entries are icons: it is asked for a player and then for the entry, or the other way round. */
    private static void theirs(MethodNode method) {
        boolean icons = false;
        for (AbstractInsnNode insn : method.instructions) icons |= insn instanceof TypeInsnNode type && type.getOpcode() == CHECKCAST && type.desc.equals(LunarNames.ICON_ENTRY);
        // The width of the list asks without looking at the entry.
        icons |= method.name.endsWith("$lunar$onGetPlayerName$0");
        if (!icons) return;
        for (AbstractInsnNode insn : method.instructions.toArray()) {
            if (!(insn instanceof MethodInsnNode asked) || !asked.owner.equals("java/util/Map")) continue;
            if (asked.name.equals("containsKey")) method.instructions.set(asked, call("theirs", "(Ljava/util/Map;Ljava/lang/Object;)Z"));
            else if (asked.name.equals("get") && asked.getNext() instanceof TypeInsnNode type && type.desc.equals(LunarNames.ICON_ENTRY)) method.instructions.set(asked, call("entry", "(Ljava/util/Map;Ljava/lang/Object;)Ljava/lang/Object;"));
        }
    }

    private static void font(MethodNode method) {
        if (method.name.equals("readGlyphSizes") && method.desc.equals("()V")) for (AbstractInsnNode insn : method.instructions.toArray()) if (insn.getOpcode() == RETURN) {
            method.instructions.insertBefore(insn, new VarInsnNode(ALOAD, 0));
            method.instructions.insertBefore(insn, new FieldInsnNode(GETFIELD, FONT, "glyphWidth", "[B"));
            method.instructions.insertBefore(insn, call("widths", "([B)V"));
        }
        if (method.name.equals("getUnicodePageLocation") && method.desc.equals("(I)" + PLACE)) before(method, ARETURN, (method.access & ACC_STATIC) == 0 ? 1 : 0, "page", "(" + PLACE + "I)" + PLACE, ILOAD);
    }
}
