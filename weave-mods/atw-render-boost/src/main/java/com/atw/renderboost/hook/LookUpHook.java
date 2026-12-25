package com.atw.renderboost.hook;

import java.util.List;
import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** The short way to an entity's data and to a chunk, and no look for walls around an armor stand (LookUps). */
public final class LookUpHook extends Hook implements Opcodes {
    static final String DATA = "net/minecraft/entity/DataWatcher", CHUNKS = "net/minecraft/client/multiplayer/ChunkProviderClient", STAND = "net/minecraft/entity/item/EntityArmorStand";
    private static final String OURS = "com/atw/renderboost/tick/LookUps", CHUNK = "net/minecraft/world/chunk/Chunk", MAP = "net/minecraft/util/LongHashMap", WORLD = "net/minecraft/world/World",
            DATUM = "net/minecraft/entity/DataWatcher$WatchableObject", OBJECTS = "[Ljava/lang/Object;", NEAR = "[L" + CHUNK + ";", INSIDE = "isEntityInsideOpaqueBlock";

    public LookUpHook() { super(DATA, CHUNKS, STAND); }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        if (node.name.equals(DATA) ? data(node) : node.name.equals(CHUNKS) ? chunks(node) : stand(node)) cfg.computeFrames();
        else System.out.println("[ATW Render Boost] A tick's work stays as it was: another " + node.name.substring(node.name.lastIndexOf('/') + 1));
    }

    static boolean data(ClassNode node) {
        MethodNode get = only(node, "getWatchedObject", "(I)L" + DATUM + ";");
        if (get == null || field(node, "atw$known") || writes(get, 1)) return false;
        node.fields.add(new FieldNode(ACC_PRIVATE | ACC_SYNTHETIC, "atw$known", OBJECTS, null, null));
        shortWay(node, get, "atw$known", OBJECTS, 1, "datum", "(" + OBJECTS + "I)Ljava/lang/Object;", "know", "(Ljava/lang/Object;I" + OBJECTS + ")" + OBJECTS, DATUM);
        return true;
    }

    static boolean chunks(ClassNode node) {
        MethodNode get = only(node, "provideChunk", "(II)L" + CHUNK + ";"), load = only(node, "loadChunk", "(II)L" + CHUNK + ";"), unload = only(node, "unloadChunk", "(II)V");
        if (get == null || load == null || unload == null || field(node, "atw$near") || writes(get, 2) || writes(load, 2) || writes(unload, 2)) return false;
        MethodInsnNode add = call(load, "add"), remove = call(unload, "remove");
        if (add == null || remove == null) return false;
        node.fields.add(new FieldNode(ACC_PRIVATE | ACC_SYNTHETIC, "atw$near", NEAR, null, null));
        for (Object[] one : new Object[][]{{load, add}, {unload, remove}}) {
            InsnList tell = new InsnList();
            tell.add(new VarInsnNode(ILOAD, 1));
            tell.add(new VarInsnNode(ILOAD, 2));
            tell.add(new VarInsnNode(ALOAD, 0));
            tell.add(new FieldInsnNode(GETFIELD, node.name, "atw$near", NEAR));
            tell.add(new MethodInsnNode(INVOKESTATIC, OURS, "changed", "(II" + NEAR + ")V", false));
            ((MethodNode) one[0]).instructions.insert((AbstractInsnNode) one[1], tell);
            ((MethodNode) one[0]).maxStack += 3;
        }
        shortWay(node, get, "atw$near", NEAR, 2, "chunk", "(" + NEAR + "II)L" + CHUNK + ";", "keep", "(L" + CHUNK + ";II" + NEAR + ")" + NEAR, null);
        return true;
    }

    /** Before the method: what is known. After it: what it has found is known from now on. The numbers it is asked with are its first ones. */
    private static void shortWay(ClassNode node, MethodNode get, String field, String type, int numbers, String ask, String asks, String keep, String keeps, String cast) {
        for (AbstractInsnNode insn : get.instructions.toArray()) if (insn.getOpcode() == ARETURN) {
            InsnList after = new InsnList();
            after.add(new InsnNode(DUP));
            for (int i = 1; i <= numbers; i++) after.add(new VarInsnNode(ILOAD, i));
            after.add(new VarInsnNode(ALOAD, 0));
            after.add(new FieldInsnNode(GETFIELD, node.name, field, type));
            after.add(new MethodInsnNode(INVOKESTATIC, OURS, keep, keeps, false));
            after.add(new VarInsnNode(ALOAD, 0));
            after.add(new InsnNode(SWAP));
            after.add(new FieldInsnNode(PUTFIELD, node.name, field, type));
            get.instructions.insertBefore(insn, after);
        }
        int found = get.maxLocals++;
        LabelNode search = new LabelNode();
        InsnList first = new InsnList();
        first.add(new VarInsnNode(ALOAD, 0));
        first.add(new FieldInsnNode(GETFIELD, node.name, field, type));
        for (int i = 1; i <= numbers; i++) first.add(new VarInsnNode(ILOAD, i));
        first.add(new MethodInsnNode(INVOKESTATIC, OURS, ask, asks, false));
        first.add(new VarInsnNode(ASTORE, found));
        first.add(new VarInsnNode(ALOAD, found));
        first.add(new JumpInsnNode(IFNULL, search));
        first.add(new VarInsnNode(ALOAD, found));
        if (cast != null) first.add(new TypeInsnNode(CHECKCAST, cast));
        first.add(new InsnNode(ARETURN));
        first.add(search);
        get.instructions.insert(first);
        get.maxStack += 5;
    }

    /** A living thing inside a wall is hurt. On the client a stand answers that with nothing at all, so there it need not look. */
    static boolean stand(ClassNode node) {
        MethodNode hurt = only(node, "attackEntityFrom", "(Lnet/minecraft/util/DamageSource;F)Z");
        if (hurt == null || only(node, INSIDE, "()Z") != null) return false;
        int[] wanted = {ALOAD, GETFIELD, GETFIELD, IFEQ, ICONST_0, IRETURN};
        AbstractInsnNode insn = HookSupport.real(hurt.instructions.getFirst());
        for (int i = 0; i < wanted.length; i++, insn = HookSupport.real(insn.getNext())) if (insn.getOpcode() != wanted[i] || i == 2 && !((FieldInsnNode) insn).name.equals("isRemote")) return false;
        MethodNode inside = new MethodNode(ACC_PUBLIC, INSIDE, "()Z", null, null);
        LabelNode look = new LabelNode();
        inside.visitFieldInsn(GETSTATIC, OURS, "walls", "Z");
        inside.instructions.add(new JumpInsnNode(IFEQ, look));
        inside.visitVarInsn(ALOAD, 0);
        inside.visitFieldInsn(GETFIELD, node.name, "worldObj", "L" + WORLD + ";");
        inside.visitFieldInsn(GETFIELD, WORLD, "isRemote", "Z");
        inside.instructions.add(new JumpInsnNode(IFEQ, look));
        inside.visitInsn(ICONST_0);
        inside.visitInsn(IRETURN);
        inside.instructions.add(look);
        inside.instructions.add(new FrameNode(F_SAME, 0, null, 0, null));
        inside.visitVarInsn(ALOAD, 0);
        inside.visitMethodInsn(INVOKESPECIAL, node.superName, INSIDE, "()Z", false);
        inside.visitInsn(IRETURN);
        inside.visitMaxs(1, 1);
        node.methods.add(inside);
        return true;
    }

    private static MethodNode only(ClassNode node, String name, String desc) {
        MethodNode found = null;
        for (MethodNode method : node.methods) if (NameParseHookStage.logicalName(method.name).equals(name) && method.desc.equals(desc)) {
            if (found != null) return null;
            found = method;
        }
        return found;
    }

    private static MethodInsnNode call(MethodNode method, String name) {
        MethodInsnNode found = null;
        for (AbstractInsnNode insn : method.instructions) if (insn instanceof MethodInsnNode && ((MethodInsnNode) insn).owner.equals(MAP) && ((MethodInsnNode) insn).name.equals(name)) {
            if (found != null) return null;
            found = (MethodInsnNode) insn;
        }
        return found;
    }

    private static boolean field(ClassNode node, String name) { for (FieldNode field : node.fields) if (field.name.equals(name)) return true; return false; }

    /** Whether one of its first numbers changes on the way. */
    private static boolean writes(MethodNode method, int numbers) {
        for (AbstractInsnNode insn : method.instructions) if (insn.getOpcode() == ISTORE && ((VarInsnNode) insn).var <= numbers || insn instanceof IincInsnNode && ((IincInsnNode) insn).var <= numbers) return true;
        return false;
    }
}
