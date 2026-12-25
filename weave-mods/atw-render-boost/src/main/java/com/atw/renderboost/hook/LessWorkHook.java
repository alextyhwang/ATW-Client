package com.atw.renderboost.hook;

import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Work of a tick that can wait until it is needed (LessWork): Lunar's random letters, its font's old lines, and clouds that look for a player. */
public final class LessWorkHook extends Hook implements Opcodes {
    /** Lunar's font for its own windows. */
    static final String LETTERS = "com/moonsworth/lunar/client/IOCHRIOHCCROCOOIOORRIRCCRCIRIH/CCIRCHROCOHOCHICRORRCIRCRRIOHR/OCCOIRIHCIHOCIOCICROCRHRHRIHCO";
    static final String FONT = "net/minecraft/client/gui/FontRenderer", CLOUD = "net/minecraft/client/particle/EntityCloudFX", OURS = "com/atw/renderboost/tick/LessWork";
    private static final String TEXT = "Ljava/lang/String;", WORLD = "net/minecraft/world/World", NEAREST = "(Lnet/minecraft/entity/Entity;D)Lnet/minecraft/entity/player/EntityPlayer;";

    public LessWorkHook() { super(LETTERS, FONT, CLOUD); }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        boolean done = node.name.equals(LETTERS) ? letters(node) : node.name.equals(FONT) ? lines(node) : clouds(node);
        if (!done) System.out.println("[ATW Render Boost] A tick's work stays as it was: another " + (node.name.equals(LETTERS) ? "font of Lunar" : node.name.substring(node.name.lastIndexOf('/') + 1)));
    }

    /** tick() makes a long string of random letters. Now it only forgets the last one, and whoever reads it makes the next. */
    static boolean letters(ClassNode node) {
        MethodNode tick = only(node, "tick", "()V");
        if (tick == null || method(node, "atw$letters") != null) return false;
        FieldInsnNode kept = null;
        boolean random = false;
        for (AbstractInsnNode insn : tick.instructions) {
            if (insn.getOpcode() == PUTFIELD || insn.getOpcode() == PUTSTATIC) {
                if (kept != null || insn.getOpcode() == PUTSTATIC) return false;
                kept = (FieldInsnNode) insn;
            }
            if (insn instanceof MethodInsnNode && ((MethodInsnNode) insn).owner.equals("java/util/concurrent/ThreadLocalRandom")) random = true;
        }
        if (kept == null || !random || !kept.desc.equals(TEXT) || !kept.owner.equals(node.name)) return false;
        for (FieldNode field : node.fields) if (field.name.equals(kept.name) && field.desc.equals(TEXT) && (field.access & ACC_PRIVATE) == 0) return false;
        int read = 0;
        for (MethodNode method : node.methods) for (AbstractInsnNode insn : method.instructions) if (insn.getOpcode() == GETFIELD && same((FieldInsnNode) insn, kept)) read++;
        if (read == 0) return false;
        for (MethodNode method : node.methods) for (AbstractInsnNode insn : method.instructions.toArray()) if (insn.getOpcode() == GETFIELD && same((FieldInsnNode) insn, kept))
            method.instructions.set(insn, new MethodInsnNode(INVOKESPECIAL, node.name, "atw$read", "()" + TEXT, false));
        tick.name = "atw$letters";
        tick.access = ACC_PRIVATE;
        MethodNode now = new MethodNode(ACC_PUBLIC, "tick", "()V", null, null);
        LabelNode later = new LabelNode();
        now.visitMethodInsn(INVOKESTATIC, OURS, "lettersNow", "()Z", false);
        now.instructions.add(new JumpInsnNode(IFEQ, later));
        now.visitVarInsn(ALOAD, 0);
        now.visitMethodInsn(INVOKESPECIAL, node.name, "atw$letters", "()V", false);
        now.visitInsn(RETURN);
        now.instructions.add(later);
        now.instructions.add(new FrameNode(F_SAME, 0, null, 0, null));
        now.visitVarInsn(ALOAD, 0);
        now.visitInsn(ACONST_NULL);
        now.visitFieldInsn(PUTFIELD, node.name, kept.name, TEXT);
        now.visitInsn(RETURN);
        now.visitMaxs(2, 1);
        node.methods.add(now);
        MethodNode reader = new MethodNode(ACC_PRIVATE, "atw$read", "()" + TEXT, null, null);
        LabelNode there = new LabelNode();
        reader.visitVarInsn(ALOAD, 0);
        reader.visitFieldInsn(GETFIELD, node.name, kept.name, TEXT);
        reader.instructions.add(new JumpInsnNode(IFNONNULL, there));
        reader.visitVarInsn(ALOAD, 0);
        reader.visitMethodInsn(INVOKESPECIAL, node.name, "atw$letters", "()V", false);
        reader.instructions.add(there);
        reader.instructions.add(new FrameNode(F_SAME, 0, null, 0, null));
        reader.visitVarInsn(ALOAD, 0);
        reader.visitFieldInsn(GETFIELD, node.name, kept.name, TEXT);
        reader.visitInsn(ARETURN);
        reader.visitMaxs(1, 1);
        node.methods.add(reader);
        return true;
    }

    private static boolean same(FieldInsnNode one, FieldInsnNode other) { return one.owner.equals(other.owner) && one.name.equals(other.name) && one.desc.equals(other.desc); }

    /** tick() goes through every kept line. In between it still counts the ticks and trims its store as before. */
    static boolean lines(ClassNode node) {
        MethodNode tick = only(node, "tick", "()V"), draw = only(node, "renderStringAtPos", "(Ljava/lang/String;ZI)V");
        if (tick == null || draw == null || method(node, "atw$lines") != null) return false;
        FieldInsnNode count = null, store = null;
        MethodInsnNode trim = null;
        long half = 0;
        int removes = 0;
        for (AbstractInsnNode insn : tick.instructions) {
            if (insn.getOpcode() == PUTFIELD) {
                if (count != null || !((FieldInsnNode) insn).desc.equals("J")) return false;
                count = (FieldInsnNode) insn;
            }
            if (insn.getOpcode() == GETFIELD && ((FieldInsnNode) insn).desc.startsWith("L")) store = (FieldInsnNode) insn;
            if (insn instanceof LdcInsnNode && ((LdcInsnNode) insn).cst instanceof Long) half = (Long) ((LdcInsnNode) insn).cst;
            if (insn instanceof MethodInsnNode) {
                if (((MethodInsnNode) insn).name.equals("trim")) trim = (MethodInsnNode) insn;
                if (((MethodInsnNode) insn).name.equals("remove")) removes++;
            }
        }
        if (count == null || store == null || trim == null || !trim.desc.equals("()Z") || trim.getOpcode() != INVOKEVIRTUAL || half != 50 || removes != 1) return false;
        // The last word a new line is made with says whether it has scrambled text.
        MethodInsnNode made = null;
        for (AbstractInsnNode insn : draw.instructions) if (insn instanceof MethodInsnNode && ((MethodInsnNode) insn).name.equals("<init>") && ((MethodInsnNode) insn).desc.equals("(Ljava/util/List;FJZ)V")) {
            if (made != null) return false;
            made = (MethodInsnNode) insn;
        }
        if (made == null || made.getPrevious().getOpcode() != ILOAD) return false;
        node.fields.add(new FieldNode(ACC_PRIVATE, "atw$scrambled", "Z", null, null));
        InsnList mark = new InsnList();
        mark.add(new VarInsnNode(ALOAD, 0));
        mark.add(new VarInsnNode(ILOAD, ((VarInsnNode) made.getPrevious()).var));
        mark.add(new VarInsnNode(ALOAD, 0));
        mark.add(new FieldInsnNode(GETFIELD, node.name, "atw$scrambled", "Z"));
        mark.add(new InsnNode(IOR));
        mark.add(new FieldInsnNode(PUTFIELD, node.name, "atw$scrambled", "Z"));
        draw.instructions.insert(made, mark);
        draw.maxStack += 3;
        tick.name = "atw$lines";
        int access = tick.access;
        tick.access = ACC_PRIVATE;
        MethodNode now = new MethodNode(access, "tick", "()V", null, null);
        LabelNode later = new LabelNode(), counted = new LabelNode();
        now.visitVarInsn(ALOAD, 0);
        now.visitFieldInsn(GETFIELD, node.name, count.name, "J");
        now.visitVarInsn(ALOAD, 0);
        now.visitFieldInsn(GETFIELD, node.name, "atw$scrambled", "Z");
        now.visitMethodInsn(INVOKESTATIC, OURS, "linesNow", "(JZ)Z", false);
        now.instructions.add(new JumpInsnNode(IFEQ, later));
        now.visitVarInsn(ALOAD, 0);
        now.visitInsn(ICONST_0);
        now.visitFieldInsn(PUTFIELD, node.name, "atw$scrambled", "Z");
        now.visitVarInsn(ALOAD, 0);
        now.visitMethodInsn(INVOKESPECIAL, node.name, "atw$lines", "()V", false);
        now.visitInsn(RETURN);
        now.instructions.add(later);
        now.instructions.add(new FrameNode(F_SAME, 0, null, 0, null));
        now.visitVarInsn(ALOAD, 0);
        now.visitFieldInsn(GETFIELD, node.name, count.name, "J");
        now.visitLdcInsn(half);
        now.visitInsn(LREM);
        now.visitInsn(LCONST_0);
        now.visitInsn(LCMP);
        now.instructions.add(new JumpInsnNode(IFNE, counted));
        now.visitVarInsn(ALOAD, 0);
        now.visitFieldInsn(GETFIELD, store.owner, store.name, store.desc);
        now.visitMethodInsn(INVOKEVIRTUAL, trim.owner, trim.name, trim.desc, false);
        now.visitInsn(POP);
        now.instructions.add(counted);
        now.instructions.add(new FrameNode(F_SAME, 0, null, 0, null));
        now.visitVarInsn(ALOAD, 0);
        now.visitInsn(DUP);
        now.visitFieldInsn(GETFIELD, node.name, count.name, "J");
        now.visitInsn(LCONST_1);
        now.visitInsn(LADD);
        now.visitFieldInsn(PUTFIELD, node.name, count.name, "J");
        now.visitInsn(RETURN);
        now.visitMaxs(4, 1);
        node.methods.add(now);
        return true;
    }

    static boolean clouds(ClassNode node) {
        MethodInsnNode found = null;
        for (MethodNode method : node.methods) for (AbstractInsnNode insn : method.instructions) if (insn instanceof MethodInsnNode && ((MethodInsnNode) insn).name.equals("getClosestPlayerToEntity")) {
            if (found != null) return false;
            found = (MethodInsnNode) insn;
        }
        if (found == null || !found.owner.equals(WORLD) || !found.desc.equals(NEAREST)) return false;
        found.setOpcode(INVOKESTATIC);
        found.owner = OURS;
        found.name = "nearest";
        found.desc = "(L" + WORLD + ";" + NEAREST.substring(1);
        return true;
    }

    private static MethodNode method(ClassNode node, String name) {
        for (MethodNode method : node.methods) if (method.name.equals(name)) return method;
        return null;
    }

    private static MethodNode only(ClassNode node, String name, String desc) {
        MethodNode found = null;
        for (MethodNode method : node.methods) if (NameParseHookStage.logicalName(method.name).equals(name) && method.desc.equals(desc)) {
            if (found != null) return null;
            found = method;
        }
        return found;
    }
}
