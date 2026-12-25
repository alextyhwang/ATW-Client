package com.atw.renderboost.hook;

import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/**
 * Lets a building buffer grow for water and lava too. WorldRenderer sees by a position in it how much room is left, and only addVertexData, by which blocks come,
 * moves that position. Fluids come corner by corner through pos and endVertex, so the buffer looked empty, never grew, and the game ended once it was full:
 * after about 7,000 corners of water with a shader pack at our size, after 18,700 at Minecraft's own.
 *
 * Now endVertex sets the position to the end of what is written before it asks for room for the next corner.
 */
public final class BufferGrowHook extends Hook implements Opcodes {
    static final String BUILDER = "net/minecraft/client/renderer/WorldRenderer";
    private static final String INTS = "java/nio/IntBuffer";
    private static volatile boolean grows;

    public BufferGrowHook() { super(BUILDER); }

    /** Small buffers are safe only then. */
    static boolean grows() { return grows; }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        if (!change(node)) { System.out.println("[ATW Render Boost] Building buffers keep Minecraft's size: WorldRenderer is another one"); return; }
        grows = true;
        cfg.computeFrames();
    }

    /** While hooks run, Weave puts something before the names of methods that Lunar replaces. */
    private static boolean named(String name, String wanted) { return name.equals(wanted) || name.endsWith("$" + wanted) && name.startsWith("$weave"); }

    static boolean change(ClassNode node) {
        boolean ints = false;
        for (FieldNode field : node.fields) if (field.name.equals("rawIntBuffer") && field.desc.equals("L" + INTS + ";")) ints = true;
        MethodNode size = null, end = null;
        for (MethodNode method : node.methods) {
            if (named(method.name, "getBufferSize") && method.desc.equals("()I")) size = method;
            if (named(method.name, "endVertex") && method.desc.equals("()V")) end = method;
        }
        if (!ints || size == null || end == null) return false;
        MethodInsnNode grow = null;
        for (AbstractInsnNode insn : end.instructions.toArray()) if (insn instanceof MethodInsnNode && named(((MethodInsnNode) insn).name, "growBuffer") && ((MethodInsnNode) insn).desc.equals("(I)V")) {
            if (grow != null) return false;
            grow = (MethodInsnNode) insn;
        }
        if (grow == null) return false;
        InsnList place = new InsnList();
        place.add(new VarInsnNode(ALOAD, 0));
        place.add(new FieldInsnNode(GETFIELD, BUILDER, "rawIntBuffer", "L" + INTS + ";"));
        place.add(new VarInsnNode(ALOAD, 0));
        place.add(new MethodInsnNode((size.access & ACC_PRIVATE) != 0 ? INVOKESPECIAL : INVOKEVIRTUAL, BUILDER, size.name, "()I", false));
        place.add(new MethodInsnNode(INVOKEVIRTUAL, INTS, "position", "(I)Ljava/nio/Buffer;", false));
        place.add(new InsnNode(POP));
        end.instructions.insertBefore(grow, place);
        end.maxStack += 2;
        return true;
    }
}
