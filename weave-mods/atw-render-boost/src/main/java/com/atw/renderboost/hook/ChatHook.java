package com.atw.renderboost.hook;

import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** The chat asks ChatPicture before it draws, and the picture is made right before the world. */
public final class ChatHook extends Hook implements Opcodes {
    static final String CHAT = "net/minecraft/client/gui/GuiNewChat", VIEW = "net/minecraft/client/renderer/EntityRenderer", OURS = "com/atw/renderboost/hud/ChatPicture";
    private static final String LIST = "Ljava/util/List;";

    public ChatHook() { super(CHAT, VIEW); }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        if (node.name.equals(CHAT) ? chat(node) : world(node)) cfg.computeFrames();
        else System.out.println("[ATW Render Boost] The chat is drawn as before: another " + node.name.substring(node.name.lastIndexOf('/') + 1));
    }

    /** Without Lunar's own clock and measure for lines that slide in, nobody could tell when they stand still. */
    static boolean chat(ClassNode node) {
        MethodNode draw = null;
        for (MethodNode method : node.methods) if (NameParseHookStage.logicalName(method.name).equals("drawChat") && method.desc.equals("(I)V")) {
            if (draw != null) return false;
            draw = method;
        }
        if (draw == null || node.interfaces.contains(OURS + "$Lines") || !field(node, "drawnChatLines", LIST) || !field(node, "scrollPos", "I") || !field(node, "lunar$percentTranslated", "F") || !field(node, "lunar$lastUpdate", "J")) return false;
        LabelNode real = new LabelNode();
        InsnList first = new InsnList();
        first.add(new VarInsnNode(ALOAD, 0));
        first.add(new VarInsnNode(ILOAD, 1));
        first.add(new VarInsnNode(ALOAD, 0));
        first.add(new FieldInsnNode(GETFIELD, CHAT, "drawnChatLines", LIST));
        first.add(new VarInsnNode(ALOAD, 0));
        first.add(new FieldInsnNode(GETFIELD, CHAT, "scrollPos", "I"));
        first.add(new FieldInsnNode(GETSTATIC, CHAT, "lunar$percentTranslated", "F"));
        first.add(new MethodInsnNode(INVOKESTATIC, OURS, "lay", "(L" + CHAT + ";I" + LIST + "IF)Z", false));
        first.add(new JumpInsnNode(IFEQ, real));
        // Lunar's clock goes on, or the next line would have slid in before anybody saw it.
        first.add(new MethodInsnNode(INVOKESTATIC, "java/lang/System", "currentTimeMillis", "()J", false));
        first.add(new FieldInsnNode(PUTSTATIC, CHAT, "lunar$lastUpdate", "J"));
        first.add(new InsnNode(RETURN));
        first.add(real);
        draw.instructions.insert(first);
        draw.maxStack = Math.max(draw.maxStack, 5);
        MethodNode lines = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC, "atw$lines", "()" + LIST, null, null);
        lines.visitVarInsn(ALOAD, 0);
        lines.visitFieldInsn(GETFIELD, CHAT, "drawnChatLines", LIST);
        lines.visitInsn(ARETURN);
        lines.visitMaxs(1, 1);
        node.methods.add(lines);
        node.interfaces.add(OURS + "$Lines");
        return true;
    }

    static boolean world(ClassNode node) {
        MethodInsnNode world = null;
        MethodNode in = null;
        for (MethodNode method : node.methods) if (NameParseHookStage.logicalName(method.name).equals("updateCameraAndRender") && method.desc.equals("(FJ)V")) for (AbstractInsnNode insn : method.instructions) {
            if (!(insn instanceof MethodInsnNode)) continue;
            MethodInsnNode call = (MethodInsnNode) insn;
            if (call.owner.equals(OURS)) return false;
            if (!call.owner.equals(VIEW) || !call.name.equals("renderWorld") || !call.desc.equals("(FJ)V")) continue;
            if (world != null) return false;
            world = call;
            in = method;
        }
        if (world == null) return false;
        in.instructions.insertBefore(world, new MethodInsnNode(INVOKESTATIC, OURS, "before", "()V", false));
        return true;
    }

    private static boolean field(ClassNode node, String name, String desc) {
        for (FieldNode field : node.fields) if (field.name.equals(name) && field.desc.equals(desc)) return true;
        return false;
    }
}
