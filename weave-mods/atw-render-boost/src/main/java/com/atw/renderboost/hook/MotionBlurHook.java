package com.atw.renderboost.hook;

import static com.atw.renderboost.hook.HookSupport.*;

import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Asks {@link com.atw.renderboost.frame.MotionBlur} before the game draws a chain of screen effects, and tells it when one goes. */
public final class MotionBlurHook extends Hook implements Opcodes {
    static final String GROUP = "net/minecraft/client/shader/ShaderGroup";
    private static final String OURS = "com/atw/renderboost/frame/MotionBlur";

    public MotionBlurHook() { super(GROUP); }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        if (!change(node)) System.out.println("[ATW Render Boost] Motion blur stays as it is: " + node.name + " is another one");
        else cfg.computeFrames();
    }

    static boolean change(ClassNode node) {
        MethodNode draw = null, delete = null;
        for (MethodNode method : node.methods) {
            if (named(method.name, "loadShaderGroup") && method.desc.equals("(F)V")) draw = method;
            if (named(method.name, "deleteShaderGroup") && method.desc.equals("()V")) delete = method;
        }
        if (draw == null || delete == null) return false;
        LabelNode theirs = new LabelNode();
        InsnList ask = new InsnList();
        ask.add(new VarInsnNode(ALOAD, 0));
        ask.add(new VarInsnNode(FLOAD, 1));
        ask.add(new MethodInsnNode(INVOKESTATIC, OURS, "draw", "(L" + GROUP + ";F)Z", false));
        ask.add(new JumpInsnNode(IFEQ, theirs));
        ask.add(new InsnNode(RETURN));
        ask.add(theirs);
        draw.instructions.insert(ask);
        InsnList tell = new InsnList();
        tell.add(new VarInsnNode(ALOAD, 0));
        tell.add(new MethodInsnNode(INVOKESTATIC, OURS, "forget", "(L" + GROUP + ";)V", false));
        delete.instructions.insert(tell);
        return true;
    }
}
