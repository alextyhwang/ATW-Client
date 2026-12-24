package com.atw.optimalzone.hook;

import com.atw.optimalzone.OptimalZoneMod;
import com.atw.optimalzone.lunar.LunarNames;
import java.util.Set;
import net.weavemc.api.Hook;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

/**
 * Lunar's minimap keeps its place, size, switch and settings, but our map is what it draws. Its own drawing and its collecting of chunks
 * stop at the first line while ours works, so they cost nothing; when ours fails, Lunar's comes back by itself.
 */
public final class LunarMapHook extends Hook implements Opcodes {
    private static final String LINK = "com/atw/optimalzone/lunar/LunarMap";
    /** What Lunar's map does with chunks and its texture, by name and what it takes. */
    private static final Set<String> WORK = Set.of(LunarNames.CHUNK_CAME + "(L", LunarNames.CHUNK_LEFT + "(L", LunarNames.UPLOAD + "()", LunarNames.MOVE + "(IIZ)", LunarNames.RESIZE + "(II)", "reset()");

    public LunarMapHook() { super(LunarNames.MAP, LunarNames.MAP_DATA); }

    @Override public void transform(ClassNode node, AssemblerConfig config) {
        if (node.name.equals(LunarNames.MAP) ? map(node) : data(node)) config.computeFrames();
        else OptimalZoneMod.log("Lunar's minimap is another one than expected, so it stays as it is.");
    }

    static boolean map(ClassNode node) {
        MethodNode make = null, draw = null, cached = null;
        for (MethodNode m : node.methods) {
            if (m.name.equals("<init>") && m.desc.equals("()V")) make = m;
            if (m.name.equals(LunarNames.DRAW) && m.desc.endsWith(";FF)V") && Type.getArgumentTypes(m.desc).length == 3) draw = m;
            if (m.name.equals(LunarNames.CACHED) && m.desc.equals("()Z")) cached = m;
        }
        if (make == null || draw == null || cached == null) return false;
        FieldInsnNode corner = null;
        for (AbstractInsnNode i : make.instructions) if (corner == null && i instanceof FieldInsnNode field && field.name.equals("TOP_RIGHT")) corner = field;
        if (corner == null || corner.getPrevious().getOpcode() != ICONST_0) return false;
        // In a profile that says nothing about it, the map is on and in the corner it always had.
        make.instructions.set(corner.getPrevious(), new InsnNode(ICONST_1));
        corner.name = "TOP_LEFT";
        for (AbstractInsnNode i : make.instructions.toArray()) {
            if (i.getOpcode() != RETURN) continue;
            make.instructions.insertBefore(i, new VarInsnNode(ALOAD, 0));
            make.instructions.insertBefore(i, new MethodInsnNode(INVOKESTATIC, LINK, "made", "(Ljava/lang/Object;)V", false));
        }
        InsnList paint = new InsnList();
        LabelNode theirs = new LabelNode();
        paint.add(painting(false));
        paint.add(new JumpInsnNode(IFEQ, theirs));
        paint.add(new InsnNode(RETURN));
        paint.add(theirs);
        draw.instructions.insert(paint);
        // Lunar draws what it may keep only now and then. The map moves in every frame.
        InsnList always = new InsnList();
        LabelNode ask = new LabelNode();
        always.add(new MethodInsnNode(INVOKESTATIC, LINK, "live", "()Z", false));
        always.add(new JumpInsnNode(IFEQ, ask));
        always.add(new InsnNode(ICONST_0));
        always.add(new InsnNode(IRETURN));
        always.add(ask);
        cached.instructions.insert(always);
        // Two that Lunar's class only inherits: how it draws in the HUD editor, and reading a profile.
        MethodNode preview = new MethodNode(ACC_PROTECTED, LunarNames.PREVIEW, draw.desc, null, null);
        LabelNode usual = new LabelNode();
        preview.instructions.add(painting(true));
        preview.instructions.add(new JumpInsnNode(IFNE, usual));
        for (int i = 0; i < 4; i++) preview.instructions.add(new VarInsnNode(i < 2 ? ALOAD : FLOAD, i));
        preview.instructions.add(new MethodInsnNode(INVOKESPECIAL, node.superName, LunarNames.PREVIEW, draw.desc, false));
        preview.instructions.add(usual);
        preview.instructions.add(new InsnNode(RETURN));
        String json = "(Lcom/google/gson/JsonObject;)V";
        MethodNode load = new MethodNode(ACC_PUBLIC, "load", json, null, null);
        load.instructions.add(new VarInsnNode(ALOAD, 1));
        load.instructions.add(new MethodInsnNode(INVOKESTATIC, LINK, "loading", json, false));
        load.instructions.add(new VarInsnNode(ALOAD, 0));
        load.instructions.add(new VarInsnNode(ALOAD, 1));
        load.instructions.add(new MethodInsnNode(INVOKESPECIAL, node.superName, "load", json, false));
        load.instructions.add(new InsnNode(RETURN));
        preview.maxStack = preview.maxLocals = 4;
        load.maxStack = load.maxLocals = 2;
        node.methods.add(preview);
        node.methods.add(load);
        return true;
    }

    private static InsnList painting(boolean preview) {
        InsnList code = new InsnList();
        code.add(new VarInsnNode(FLOAD, 2));
        code.add(new VarInsnNode(FLOAD, 3));
        code.add(new InsnNode(preview ? ICONST_1 : ICONST_0));
        code.add(new MethodInsnNode(INVOKESTATIC, LINK, "draw", "(FFZ)Z", false));
        return code;
    }

    static boolean data(ClassNode node) {
        int found = 0;
        for (MethodNode m : node.methods) {
            if ((m.access & (ACC_PUBLIC | ACC_STATIC)) != ACC_PUBLIC || !m.desc.endsWith(")V")) continue;
            // An object's own type does not matter, only that it is one object.
            String key = m.name + (m.desc.startsWith("(L") && Type.getArgumentTypes(m.desc).length == 1 ? "(L" : m.desc.substring(0, m.desc.length() - 1));
            if (!WORK.contains(key)) continue;
            found++;
            InsnList stop = new InsnList();
            LabelNode theirs = new LabelNode();
            stop.add(new MethodInsnNode(INVOKESTATIC, LINK, "live", "()Z", false));
            stop.add(new JumpInsnNode(IFEQ, theirs));
            stop.add(new InsnNode(RETURN));
            stop.add(theirs);
            m.instructions.insert(stop);
        }
        return found == WORK.size();
    }
}
