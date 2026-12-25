package com.atw.renderboost.hook;

import static com.atw.renderboost.hook.HookSupport.*;

import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Gives the sky its later place ({@link com.atw.renderboost.sky.SkyLater}) and leaves out an empty picture of outlines ({@link com.atw.renderboost.sky.OutlinePicture}). */
public final class SkyHook extends Hook implements Opcodes {
    static final String VIEW = "net/minecraft/client/renderer/EntityRenderer", WORLD = "net/minecraft/client/renderer/RenderGlobal", STATE = "net/minecraft/client/renderer/GlStateManager";
    private static final String OURS = "com/atw/renderboost/sky/", LAYER = "(Lnet/minecraft/util/EnumWorldBlockLayer;DILnet/minecraft/entity/Entity;)I";

    public SkyHook() { super(VIEW, WORLD); }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        if (node.name.equals(VIEW) ? sky(node) : outlines(node)) cfg.computeFrames();
        else System.out.println("[ATW Render Boost] The sky's order is left as it is: " + node.name + " is another one");
    }

    static boolean sky(ClassNode node) {
        MethodNode world = null, fog = null;
        for (MethodNode method : node.methods) {
            if (named(method.name, "renderWorldPass") && method.desc.equals("(IFJ)V")) world = method;
            if (named(method.name, "setupFog") && method.desc.equals("(IF)V")) fog = method;
        }
        if (world == null || fog == null) return false;
        MethodInsnNode sky = null, lens = null;
        AbstractInsnNode after = null;
        int layers = 0;
        for (AbstractInsnNode insn : world.instructions.toArray()) {
            if (!(insn instanceof MethodInsnNode)) continue;
            MethodInsnNode call = (MethodInsnNode) insn;
            if (sky == null && call.owner.equals("org/lwjgl/util/glu/Project") && call.name.equals("gluPerspective") && call.desc.equals("(FFFF)V")) lens = call;
            if (call.owner.equals(WORLD) && call.name.equals("renderSky") && call.desc.equals("(FI)V")) { if (sky != null || layers > 0) return false; sky = call; }
            if (call.owner.equals(WORLD) && call.name.equals("renderBlockLayer") && call.desc.equals(LAYER)) layers++;
            // The first thing after the three solid layers that everybody passes.
            if (after == null && layers == 3 && call.owner.equals(STATE) && call.name.equals("shadeModel")) after = back(call);
        }
        // The fourth is water and glass.
        if (sky == null || lens == null || after == null || layers != 4 || !(after instanceof IntInsnNode)) return false;
        world.instructions.set(lens, new MethodInsnNode(INVOKESTATIC, OURS + "SkyLater", "perspective", "(FFFF)V", false));
        world.instructions.insertBefore(sky, new VarInsnNode(ALOAD, 0));
        world.instructions.set(sky, new MethodInsnNode(INVOKESTATIC, OURS + "SkyLater", "sky", "(L" + WORLD + ";FILjava/lang/Object;)V", false));
        world.instructions.insertBefore(after, new MethodInsnNode(INVOKESTATIC, OURS + "SkyLater", "draw", "()V", false));
        MethodNode ask = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC, "atw$fog", "(IF)V", null, null);
        ask.instructions.add(new VarInsnNode(ALOAD, 0));
        ask.instructions.add(new VarInsnNode(ILOAD, 1));
        ask.instructions.add(new VarInsnNode(FLOAD, 2));
        ask.instructions.add(new MethodInsnNode((fog.access & ACC_PRIVATE) != 0 ? INVOKESPECIAL : INVOKEVIRTUAL, VIEW, fog.name, "(IF)V", false));
        ask.instructions.add(new InsnNode(RETURN));
        ask.maxStack = ask.maxLocals = 3;
        node.methods.add(ask);
        node.interfaces.add(OURS + "SkyPlace");
        return true;
    }

    static boolean outlines(ClassNode node) {
        for (MethodNode method : node.methods) if (named(method.name, "renderEntityOutlineFramebuffer") && method.desc.equals("()V")) {
            InsnList ask = new InsnList();
            LabelNode copy = new LabelNode();
            ask.add(new VarInsnNode(ALOAD, 0));
            ask.add(new MethodInsnNode(INVOKESTATIC, OURS + "OutlinePicture", "empty", "(L" + WORLD + ";)Z", false));
            ask.add(new JumpInsnNode(IFEQ, copy));
            ask.add(new InsnNode(RETURN));
            ask.add(copy);
            method.instructions.insert(ask);
            return true;
        }
        return false;
    }
}
