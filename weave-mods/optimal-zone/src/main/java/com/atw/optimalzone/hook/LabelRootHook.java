package com.atw.optimalzone.hook;

import com.atw.optimalzone.hook.FastLabelHook.Cursor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Skip construction of a throwaway chat component only for the known flat player name. */
final class LabelRootHook implements Opcodes {
    static final String PLAYER = "net/minecraft/entity/player/EntityPlayer";
    static final String CLIENT = "net/minecraft/client/entity/AbstractClientPlayer";
    static final String REMOTE = "net/minecraft/client/entity/EntityOtherPlayerMP";
    private static final String LIVING = "net/minecraft/entity/EntityLivingBase";
    private static final String ROOT = "com/atw/optimalzone/render/LabelRoot";
    private static final String CHAT = "net/minecraft/util/IChatComponent";
    private static final String STYLE = "net/minecraft/util/ChatStyle";
    private static final String TEXT = "net/minecraft/util/ChatComponentText";
    private static final String CLICK = "net/minecraft/event/ClickEvent";
    private static final String BUILDER = "java/lang/StringBuilder";
    private static final String STRING = "()Ljava/lang/String;";

    // Definitions can arrive in any order. Each class certifies its own part of the chain.
    static boolean mark(ClassNode node) {
        String marker = switch (node.name) {
            case PLAYER -> LIVING.equals(node.superName) ? ROOT + "$Player" : null;
            case CLIENT -> PLAYER.equals(node.superName) ? ROOT + "$Client" : null;
            case REMOTE -> CLIENT.equals(node.superName) ? ROOT + "$Remote" : null;
            default -> null;
        };
        if (marker == null || node.interfaces.contains(marker)) return false;
        boolean found = false;
        for (MethodNode m : node.methods) {
            if (!m.name.endsWith("getDisplayName") || !m.desc.equals("()L" + CHAT + ";")) continue;
            if (!PLAYER.equals(node.name) || found || !m.name.equals("getDisplayName") || !flatName(m)) return false;
            found = true;
        }
        if (PLAYER.equals(node.name) && !found) return false;
        node.interfaces.add(marker);
        return true;
    }

    // The root is the live team-formatted string. The only other writes set click,
    // hover and insertion styles. Reject siblings, callbacks and replaced getters.
    private static boolean flatName(MethodNode m) {
        if ((m.access & (ACC_STATIC | ACC_SYNCHRONIZED)) != 0 || !m.tryCatchBlocks.isEmpty()) return false;
        AbstractInsnNode first = m.instructions.getFirst();
        while (first != null && first.getOpcode() < 0) first = first.getNext();
        if (!(first instanceof TypeInsnNode text) || first.getOpcode() != NEW || !TEXT.equals(text.desc)) return false;
        Cursor c = new Cursor(first);
        return c.op(DUP) && c.load(ALOAD, 0) && c.call(INVOKEVIRTUAL, PLAYER, "getTeam", "()Lnet/minecraft/scoreboard/Team;")
                && name(c) && c.call(INVOKESTATIC, "net/minecraft/scoreboard/ScorePlayerTeam", "formatPlayerName",
                "(Lnet/minecraft/scoreboard/Team;Ljava/lang/String;)Ljava/lang/String;")
                && c.call(INVOKESPECIAL, TEXT, "<init>", "(Ljava/lang/String;)V") && c.load(ASTORE, 1)
                && style(c) && c.type(NEW, CLICK) && c.op(DUP)
                && c.take() instanceof FieldInsnNode f && f.getOpcode() == GETSTATIC && f.owner.equals(CLICK + "$Action")
                && f.name.equals("SUGGEST_COMMAND") && f.desc.equals("L" + CLICK + "$Action;")
                && c.type(NEW, BUILDER) && c.op(DUP) && c.call(INVOKESPECIAL, BUILDER, "<init>", "()V")
                && appendLiteral(c) && name(c) && append(c) && appendLiteral(c)
                && c.call(INVOKEVIRTUAL, BUILDER, "toString", STRING)
                && c.call(INVOKESPECIAL, CLICK, "<init>", "(L" + CLICK + "$Action;Ljava/lang/String;)V")
                && c.call(INVOKEVIRTUAL, STYLE, "setChatClickEvent", "(L" + CLICK + ";)L" + STYLE + ";")
                && c.op(POP) && style(c) && c.load(ALOAD, 0)
                && c.call(INVOKEVIRTUAL, PLAYER, "getHoverEvent", "()Lnet/minecraft/event/HoverEvent;")
                && c.call(INVOKEVIRTUAL, STYLE, "setChatHoverEvent", "(Lnet/minecraft/event/HoverEvent;)L" + STYLE + ";")
                && c.op(POP) && style(c) && name(c)
                && c.call(INVOKEVIRTUAL, STYLE, "setInsertion", "(Ljava/lang/String;)L" + STYLE + ";")
                && c.op(POP) && c.load(ALOAD, 1) && c.op(ARETURN) && c.take() == null;
    }

    private static boolean name(Cursor c) {
        return c.load(ALOAD, 0) && c.call(INVOKEVIRTUAL, PLAYER, "getName", STRING);
    }

    private static boolean style(Cursor c) {
        return c.load(ALOAD, 1) && c.call(INVOKEINTERFACE, CHAT, "getChatStyle", "()L" + STYLE + ";");
    }

    private static boolean appendLiteral(Cursor c) {
        return c.take() instanceof LdcInsnNode literal && literal.cst instanceof String && append(c);
    }

    private static boolean append(Cursor c) {
        return c.call(INVOKEVIRTUAL, BUILDER, "append", "(Ljava/lang/String;)L" + BUILDER + ";");
    }

    static boolean install(MethodNode m) {
        if (!m.name.endsWith("impl$renderLivingLabel") || !m.desc.equals(
                "(L" + LIVING + ";Lnet/kyori/adventure/text/TextComponent;DDDI)D")
                || (m.access & ACC_STATIC) != 0 || !m.tryCatchBlocks.isEmpty()) return false;
        MethodInsnNode display = null;
        for (AbstractInsnNode n : m.instructions) {
            if (!(n instanceof MethodInsnNode call)) continue;
            if (ROOT.equals(call.owner)) return false;
            if (!call.name.equals("getDisplayName") || !call.owner.equals(LIVING)) continue;
            if (display != null || call.getOpcode() != INVOKEVIRTUAL || !call.desc.equals("()L" + CHAT + ";")) return false;
            display = call;
        }
        if (display == null) return false;
        AbstractInsnNode start = display.getPrevious();
        if (!(start instanceof VarInsnNode load) || start.getOpcode() != ALOAD || load.var != 1) return false;
        Cursor c = new Cursor(display);
        if (!c.load(ASTORE, 14)) return false;
        skipPadding(c);
        if (!c.load(ALOAD, 1) || !c.call(INVOKEVIRTUAL, LIVING, "getName", STRING) || !c.load(ASTORE, 15)) return false;
        skipPadding(c);
        if (!c.load(ALOAD, 1) || !c.type(INSTANCEOF, CLIENT)
                || !(c.take() instanceof JumpInsnNode other) || other.getOpcode() != IFEQ
                || !c.load(ALOAD, 14) || !c.call(INVOKEINTERFACE, CHAT, "getUnformattedText", STRING)
                || !c.call(INVOKEVIRTUAL, "java/lang/String", "isEmpty", "()Z")
                || !(c.take() instanceof JumpInsnNode empty) || empty.getOpcode() != IFNE || empty.label != other.label)
            return false;
        for (AbstractInsnNode n = empty.getNext(); n != null; n = n.getNext())
            if (n instanceof VarInsnNode v && v.var == 14 && v.getOpcode() == ALOAD) return false;

        LabelNode fallback = new LabelNode(), eligible = new LabelNode();
        InsnList code = new InsnList();
        code.add(new VarInsnNode(ALOAD, 1));
        code.add(new MethodInsnNode(INVOKESTATIC, ROOT, "nonempty", "(Ljava/lang/Object;)Z", false));
        code.add(new JumpInsnNode(IFEQ, fallback));
        code.add(new VarInsnNode(ALOAD, 1));
        code.add(new MethodInsnNode(INVOKEVIRTUAL, LIVING, "getName", STRING, false));
        code.add(new VarInsnNode(ASTORE, 15));
        code.add(new JumpInsnNode(GOTO, eligible));
        code.add(fallback);
        m.instructions.insertBefore(start, code);
        m.instructions.insert(empty, eligible);
        return true;
    }

    // The captured Lunar method jumps past unreachable NOP/ATHROW padding.
    static void skipPadding(Cursor c) {
        if (new Cursor(c.current).take() instanceof JumpInsnNode jump && jump.getOpcode() == GOTO)
            c.current = jump.label;
    }
}
