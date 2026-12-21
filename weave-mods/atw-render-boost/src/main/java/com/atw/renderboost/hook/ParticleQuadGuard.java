package com.atw.renderboost.hook;

import org.objectweb.asm.tree.*;
import static org.objectweb.asm.Opcodes.*;

/** Recognize the callback-free OptiFine path before folding any vertex completions. */
final class ParticleQuadGuard {
    private static final String WR = "net/minecraft/client/renderer/WorldRenderer";
    private static final String FORMAT = "net/minecraft/client/renderer/vertex/VertexFormat";
    private static final String ELEMENT = "Lnet/minecraft/client/renderer/vertex/VertexFormatElement;";
    private static final String ACCESS = "com/atw/renderboost/particle/ParticleBufferAccess$Quad";

    private ParticleQuadGuard() {}

    static boolean install(ClassNode node, MethodInsnNode shaders) {
        if (!WR.equals(node.name) || node.interfaces.contains(ACCESS) || shaders == null
                || !"net/optifine/Config".equals(shaders.owner)) return false;
        MethodNode end = null, grow = null;
        for (MethodNode method : node.methods) {
            if ("atwboost$remainingInts".equals(method.name) || "atwboost$commitQuad".equals(method.name)) return false;
            if ("endVertex".equals(method.name) && "()V".equals(method.desc)) end = method;
            if ("growBuffer".equals(method.name) && "(I)V".equals(method.desc)) grow = method;
        }
        if (!plain(end) || !plain(grow)) return false;
        // With sufficient int view capacity growBuffer immediately returns. The
        // fourth endVertex performs the final cursor reset for the entire quad.
        Cursor g = new Cursor(grow);
        if (!g.local(ILOAD, 1) || !g.local(ALOAD, 0) || !g.field(GETFIELD, "rawIntBuffer", "Ljava/nio/IntBuffer;")
                || !g.call(INVOKEVIRTUAL, "java/nio/IntBuffer", "remaining", "()I") || !g.returnsOn(IF_ICMPLE)) return false;
        Cursor c = new Cursor(end);
        if (!c.local(ALOAD, 0) || !c.op(DUP) || !c.field(GETFIELD, "vertexCount", "I")
                || !c.op(ICONST_1) || !c.op(IADD) || !c.field(PUTFIELD, "vertexCount", "I")
                || !c.local(ALOAD, 0) || !c.local(ALOAD, 0) || !c.field(GETFIELD, "vertexFormat", "L" + FORMAT + ";")
                || !c.call(INVOKEVIRTUAL, FORMAT, "getIntegerSize", "()I") || !c.call(INVOKESPECIAL, WR, "growBuffer", "(I)V")
                || !c.local(ALOAD, 0) || !c.op(ICONST_0) || !c.field(PUTFIELD, "vertexFormatIndex", "I")
                || !c.local(ALOAD, 0) || !c.local(ALOAD, 0) || !c.field(GETFIELD, "vertexFormat", "L" + FORMAT + ";")
                || !c.local(ALOAD, 0) || !c.field(GETFIELD, "vertexFormatIndex", "I")
                || !c.call(INVOKEVIRTUAL, FORMAT, "getElement", "(I)" + ELEMENT)
                || !c.field(PUTFIELD, "vertexFormatElement", ELEMENT)
                || !c.call(INVOKESTATIC, shaders.owner, "isShaders", "()Z") || !c.returnsOn(IFEQ)) return false;

        MethodNode space = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC, "atwboost$remainingInts", "()I", null, null);
        space.instructions.add(new VarInsnNode(ALOAD, 0));
        space.instructions.add(new FieldInsnNode(GETFIELD, WR, "rawIntBuffer", "Ljava/nio/IntBuffer;"));
        space.instructions.add(new MethodInsnNode(INVOKEVIRTUAL, "java/nio/IntBuffer", "remaining", "()I", false));
        space.instructions.add(new InsnNode(IRETURN));
        space.maxLocals = space.maxStack = 1;

        MethodNode commit = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC, "atwboost$commitQuad", "()V", null, null);
        InsnList out = commit.instructions;
        out.add(new VarInsnNode(ALOAD, 0));
        out.add(new InsnNode(DUP));
        out.add(new FieldInsnNode(GETFIELD, WR, "vertexCount", "I"));
        out.add(new InsnNode(ICONST_3));
        out.add(new InsnNode(IADD));
        out.add(new FieldInsnNode(PUTFIELD, WR, "vertexCount", "I"));
        out.add(new VarInsnNode(ALOAD, 0));
        out.add(new MethodInsnNode(INVOKEVIRTUAL, WR, "endVertex", "()V", false));
        out.add(new InsnNode(RETURN));
        commit.maxLocals = 1;
        commit.maxStack = 3;
        node.interfaces.add(ACCESS);
        node.methods.add(space);
        node.methods.add(commit);
        return true;
    }

    private static boolean plain(MethodNode method) {
        return method != null && (method.access & (ACC_STATIC | ACC_SYNCHRONIZED)) == 0
                && (method.tryCatchBlocks == null || method.tryCatchBlocks.isEmpty());
    }

    private static final class Cursor {
        AbstractInsnNode next;
        Cursor(MethodNode method) { next = opcode(method.instructions.getFirst()); }
        private static AbstractInsnNode opcode(AbstractInsnNode n) {
            while (n != null && n.getOpcode() < 0) n = n.getNext();
            return n;
        }
        boolean op(int code) {
            if (next == null || next.getOpcode() != code) return false;
            next = opcode(next.getNext());
            return true;
        }
        boolean local(int code, int slot) {
            return next instanceof VarInsnNode && ((VarInsnNode)next).var == slot && op(code);
        }
        boolean field(int code, String name, String desc) {
            if (!(next instanceof FieldInsnNode)) return false;
            FieldInsnNode f = (FieldInsnNode)next;
            return WR.equals(f.owner) && name.equals(f.name) && desc.equals(f.desc) && op(code);
        }
        boolean call(int code, String owner, String name, String desc) {
            if (!(next instanceof MethodInsnNode)) return false;
            MethodInsnNode m = (MethodInsnNode)next;
            return owner.equals(m.owner) && name.equals(m.name) && desc.equals(m.desc) && !m.itf && op(code);
        }
        boolean returnsOn(int code) {
            if (!(next instanceof JumpInsnNode) || next.getOpcode() != code) return false;
            AbstractInsnNode target = opcode(((JumpInsnNode)next).label);
            return target != null && target.getOpcode() == RETURN;
        }
    }
}
