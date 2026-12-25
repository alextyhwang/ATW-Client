package com.atw.renderboost.hook;

import java.util.ArrayList;
import java.util.List;
import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Lunar's pictures say when they begin to load or to move, and whether they are idle (Pictures). The names are those of the one Lunar we use for 1.8.9. */
public final class PictureHook extends Hook implements Opcodes {
    private static final String PLACE = "com/moonsworth/lunar/client/IIOICIIORRIICOHHOCHCICOHHIRHOO/CIHOOIHOIROIIRCORCCHIOIIOCICCH/";
    static final String ALL = PLACE + "CCIRCHROCOHOCHICRORRCIRCRRIOHR", FILE = ALL + "/CIHOOIHOIROIIRCORCCHIOIIOCICCH", MADE = PLACE + "CIRIIHOCHOHHOCRRRHORICIIOHOIHC";
    private static final String OURS = "com/atw/renderboost/tick/Pictures", PICTURE = OURS + "$Picture", MAP = "java/util/WeakHashMap", EACH = "(Ljava/util/function/BiConsumer;)V";

    public PictureHook() { super(ALL, FILE, MADE); }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        if (node.name.equals(ALL) ? all(node) : node.name.equals(FILE) ? file(node) : made(node)) cfg.computeFrames();
        else System.out.println("[ATW Render Boost] A tick's work stays as it was: another " + (node.name.equals(ALL) ? "list of" : "kind of") + " Lunar's pictures");
    }

    static boolean all(ClassNode node) {
        MethodInsnNode found = null;
        for (MethodNode method : node.methods) for (AbstractInsnNode insn : method.instructions) if (insn instanceof MethodInsnNode) {
            MethodInsnNode call = (MethodInsnNode) insn;
            if (!call.owner.equals(MAP) || !call.name.equals("forEach") || !call.desc.equals(EACH)) continue;
            if (found != null) return false;
            found = call;
        }
        if (found == null) return false;
        found.setOpcode(INVOKESTATIC);
        found.owner = OURS;
        found.name = "walk";
        found.desc = "(L" + MAP + ";" + EACH.substring(1);
        return true;
    }

    /** One from a file: idle when nothing of it moves, nothing is counted down and nothing loads. That is what its update() asks, in this order. */
    static boolean file(ClassNode node) {
        MethodNode update = update(node);
        if (update == null) return false;
        List<FieldInsnNode> asked = asked(update, IFNULL, IFLE, IFNONNULL);
        if (asked == null || !asked.get(1).desc.equals("I") || !asked.get(2).desc.equals("Ljava/util/concurrent/Future;")) return false;
        MethodNode idle = idle(node);
        LabelNode no = new LabelNode();
        int[] jumps = {IFNONNULL, IFGT, IFNONNULL};
        for (int i = 0; i < 3; i++) {
            idle.visitVarInsn(ALOAD, 0);
            idle.visitFieldInsn(GETFIELD, node.name, asked.get(i).name, asked.get(i).desc);
            idle.instructions.add(new JumpInsnNode(jumps[i], no));
        }
        return end(node, idle, no, asked);
    }

    /** One that is made by code: idle unless its state is "loading". */
    static boolean made(ClassNode node) {
        MethodNode update = update(node);
        if (update == null) return false;
        List<AbstractInsnNode> first = real(update);
        if (first.size() < 4 || first.get(0).getOpcode() != ALOAD || first.get(1).getOpcode() != GETFIELD || first.get(2).getOpcode() != GETSTATIC || first.get(3).getOpcode() != IF_ACMPNE
                || HookSupport.real(((JumpInsnNode) first.get(3)).label).getOpcode() != RETURN) return false;
        FieldInsnNode state = (FieldInsnNode) first.get(1), loading = (FieldInsnNode) first.get(2);
        MethodNode idle = idle(node);
        LabelNode no = new LabelNode();
        idle.visitVarInsn(ALOAD, 0);
        idle.visitFieldInsn(GETFIELD, node.name, state.name, state.desc);
        idle.visitFieldInsn(GETSTATIC, loading.owner, loading.name, loading.desc);
        idle.instructions.add(new JumpInsnNode(IF_ACMPEQ, no));
        List<FieldInsnNode> asked = new ArrayList<>();
        asked.add(state);
        return end(node, idle, no, asked);
    }

    private static MethodNode update(ClassNode node) {
        if (node.interfaces.contains(PICTURE)) return null;
        for (MethodNode method : node.methods) if (method.name.equals("update") && method.desc.equals("()V")) return method;
        return null;
    }

    /** The fields of this that the method asks first, each behind the next, before its first return. Null when it does so in another way than with these jumps. */
    private static List<FieldInsnNode> asked(MethodNode update, int... jumps) {
        List<FieldInsnNode> out = new ArrayList<>();
        List<AbstractInsnNode> code = real(update);
        for (int i = 0; i < code.size() && out.size() < jumps.length; i++) {
            if (!(code.get(i) instanceof JumpInsnNode)) continue;
            if (code.get(i).getOpcode() != jumps[out.size()] || i < 2 || code.get(i - 1).getOpcode() != GETFIELD || code.get(i - 2).getOpcode() != ALOAD) return null;
            out.add((FieldInsnNode) code.get(i - 1));
            if (out.size() == jumps.length && code.get(i + 1).getOpcode() != RETURN) return null;
        }
        return out.size() == jumps.length ? out : null;
    }

    private static List<AbstractInsnNode> real(MethodNode method) {
        List<AbstractInsnNode> out = new ArrayList<>();
        for (AbstractInsnNode insn : method.instructions) if (insn.getOpcode() >= 0) out.add(insn);
        return out;
    }

    private static MethodNode idle(ClassNode node) { return new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC, "atw$idle", "()Z", null, null); }

    private static boolean end(ClassNode node, MethodNode idle, LabelNode no, List<FieldInsnNode> asked) {
        // Who changes one of these fields tells it. Only the class itself can.
        for (FieldInsnNode one : asked) for (FieldNode field : node.fields) if (field.name.equals(one.name) && (field.access & ACC_PRIVATE) == 0) return false;
        int told = 0;
        for (MethodNode method : node.methods) for (AbstractInsnNode insn : method.instructions.toArray()) {
            if (insn.getOpcode() != PUTFIELD || method.name.equals("update") || method.name.equals("<init>")) continue;
            boolean ours = false;
            for (FieldInsnNode one : asked) ours |= one.name.equals(((FieldInsnNode) insn).name) && one.owner.equals(((FieldInsnNode) insn).owner);
            if (!ours) continue;
            if ((method.access & ACC_STATIC) != 0) return false;
            InsnList tell = new InsnList();
            tell.add(new VarInsnNode(ALOAD, 0));
            tell.add(new MethodInsnNode(INVOKESTATIC, OURS, "wake", "(Ljava/lang/Object;)V", false));
            method.instructions.insert(insn, tell);
            method.maxStack++;
            told++;
        }
        if (told == 0) return false;
        idle.visitInsn(ICONST_1);
        idle.visitInsn(IRETURN);
        idle.instructions.add(no);
        idle.instructions.add(new FrameNode(F_SAME, 0, null, 0, null));
        idle.visitInsn(ICONST_0);
        idle.visitInsn(IRETURN);
        idle.visitMaxs(2, 1);
        node.methods.add(idle);
        node.interfaces.add(PICTURE);
        return true;
    }
}
