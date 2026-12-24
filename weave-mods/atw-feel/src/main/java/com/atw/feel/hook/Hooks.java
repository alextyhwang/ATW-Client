package com.atw.feel.hook;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

final class Hooks {
    private Hooks() {}

    static MethodInsnNode call(String owner, String name, String descriptor) {
        return new MethodInsnNode(Opcodes.INVOKESTATIC, "com/atw/feel/" + owner, name, descriptor, false);
    }

    /** The call with its arguments: numbers of object variables. */
    static InsnList with(MethodInsnNode call, int... objects) {
        InsnList list = new InsnList();
        for (int one : objects) list.add(new VarInsnNode(Opcodes.ALOAD, one));
        list.add(call);
        return list;
    }

    static MethodNode find(ClassNode node, String name, String descriptor) {
        for (MethodNode method : node.methods) if (method.name.equals(name) && method.desc.equals(descriptor)) return method;
        System.err.println("[ATW Feel] " + node.name + "." + name + " is missing, its part stays as Minecraft has it.");
        return null;
    }

    static void first(MethodNode method, InsnList list) { if (method != null) method.instructions.insert(list); }

    /** Before every return of the method. */
    static void last(MethodNode method, MethodInsnNode call, int... objects) {
        if (method == null) return;
        for (AbstractInsnNode one : method.instructions.toArray())
            if (one.getOpcode() >= Opcodes.IRETURN && one.getOpcode() <= Opcodes.RETURN)
                method.instructions.insertBefore(one, with((MethodInsnNode) call.clone(null), objects));
    }
}
