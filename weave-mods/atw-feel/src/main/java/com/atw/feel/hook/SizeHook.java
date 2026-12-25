package com.atw.feel.hook;

import net.weavemc.api.Hook;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Linux: LWJGL asks the X server for the size of the window up to five times for every movement of the mouse, and waits for each answer. Now it asks ten times a second. */
public final class SizeHook extends Hook {
    private static final String MOUSE = "org/lwjgl/opengl/LinuxMouse", ASK = "(JJ)I", OURS = "atw$";
    public SizeHook() { super(MOUSE); }

    @Override public void transform(ClassNode node, AssemblerConfig config) {
        int found = 0;
        for (String size : new String[]{"nGetWindowWidth", "nGetWindowHeight"}) {
            if (Hooks.find(node, size, ASK) == null) return;
            for (MethodNode method : node.methods) for (AbstractInsnNode one : method.instructions.toArray())
                if (one instanceof MethodInsnNode && ((MethodInsnNode) one).owner.equals(MOUSE) && ((MethodInsnNode) one).name.equals(size)) { ((MethodInsnNode) one).name = OURS + size; found++; }
            node.methods.add(remembered(size));
        }
        if (found > 0) config.computeFrames();
    }

    /** int known = Sizes.known(window, which); return known >= 0 ? known : Sizes.learn(window, which, nGet..(display, window)); */
    private static MethodNode remembered(String size) {
        int which = size.endsWith("Width") ? Opcodes.ICONST_0 : Opcodes.ICONST_1;
        MethodNode method = new MethodNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC, OURS + size, ASK, null, null);
        InsnList code = method.instructions;
        LabelNode ask = new LabelNode();
        code.add(new VarInsnNode(Opcodes.LLOAD, 2));
        code.add(new InsnNode(which));
        code.add(Hooks.call("Sizes", "known", "(JI)I"));
        code.add(new InsnNode(Opcodes.DUP));
        code.add(new JumpInsnNode(Opcodes.IFLT, ask));
        code.add(new InsnNode(Opcodes.IRETURN));
        code.add(ask);
        code.add(new InsnNode(Opcodes.POP));
        code.add(new VarInsnNode(Opcodes.LLOAD, 2));
        code.add(new InsnNode(which));
        code.add(new VarInsnNode(Opcodes.LLOAD, 0));
        code.add(new VarInsnNode(Opcodes.LLOAD, 2));
        code.add(new MethodInsnNode(Opcodes.INVOKESTATIC, MOUSE, size, ASK, false));
        code.add(Hooks.call("Sizes", "learn", "(JII)I"));
        code.add(new InsnNode(Opcodes.IRETURN));
        method.maxStack = 7;
        method.maxLocals = 4;
        return method;
    }
}
