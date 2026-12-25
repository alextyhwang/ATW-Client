package com.atw.renderboost.hook;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

final class HookSupport {
    // The Windows launcher selects Zink for bundled Java. Let explicit test switches win.
    static boolean zinkFeature(String key) {
        String value = System.getenv(key);
        return value == null ? "zink".equals(System.getenv("GALLIUM_DRIVER")) || com.atw.renderboost.MacOptions.on("players") : "1".equals(value);
    }

    static final String RUNTIME = "com/atw/renderboost/RenderRuntime";
    static MethodInsnNode call(String name, String descriptor) {
        return new MethodInsnNode(Opcodes.INVOKESTATIC, RUNTIME, name, descriptor, false);
    }
    /** Finally wrapper catches implicit exceptions as well as explicit ATHROW. */
    static void scope(MethodNode method, String enter, String exit) {
        LabelNode start = new LabelNode(), end = new LabelNode(), handler = new LabelNode();
        InsnList head = new InsnList();
        head.add(call(enter, "()V"));
        head.add(start);
        method.instructions.insert(head);
        for (AbstractInsnNode insn : method.instructions.toArray()) {
            if (insn.getOpcode() == Opcodes.RETURN) method.instructions.insertBefore(insn, call(exit, "()V"));
        }
        method.instructions.add(end);
        method.instructions.add(handler);
        method.instructions.add(call(exit, "()V")); // Leaves the Throwable on stack.
        method.instructions.add(new InsnNode(Opcodes.ATHROW));
        method.tryCatchBlocks.add(new TryCatchBlockNode(start, end, handler, null));
    }
    static boolean installed(MethodNode method) {
        for (AbstractInsnNode insn : method.instructions) {
            if (insn instanceof MethodInsnNode && RUNTIME.equals(((MethodInsnNode) insn).owner)) return true;
        }
        return false;
    }

    static void get(ClassNode node, String name, String field, String desc) { get(node, name, field, desc, desc); }

    static void get(ClassNode node, String name, String field, String as, String desc) {
        Type type = Type.getType(desc);
        MethodNode method = new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_SYNTHETIC, name, "()" + as, null, null);
        method.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
        method.instructions.add(new FieldInsnNode(Opcodes.GETFIELD, node.name, field, desc));
        method.instructions.add(new InsnNode(type.getOpcode(Opcodes.IRETURN)));
        method.maxStack = type.getSize();
        method.maxLocals = 1;
        node.methods.add(method);
    }

    static AbstractInsnNode real(AbstractInsnNode insn) { while (insn.getOpcode() < 0) insn = insn.getNext(); return insn; }

    static AbstractInsnNode back(AbstractInsnNode insn) { do insn = insn.getPrevious(); while (insn.getOpcode() < 0); return insn; }

    /** While hooks run, Weave puts something before the names of methods that Lunar replaces. */
    static boolean named(String name, String wanted) { return name.equals(wanted) || name.endsWith("$" + wanted) && name.startsWith("$weave"); }
}
