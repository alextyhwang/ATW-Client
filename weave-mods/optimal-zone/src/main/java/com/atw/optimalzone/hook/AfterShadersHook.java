package com.atw.optimalzone.hook;

import net.weavemc.api.Hook;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Tells {@link com.atw.optimalzone.render.AfterShaders} that the world is about to be drawn, and that it is, before the HUD. */
public final class AfterShadersHook extends Hook {
    private static final String RENDERER = "net/minecraft/client/renderer/EntityRenderer", BRIDGE = "com/atw/optimalzone/render/AfterShaders";

    public AfterShadersHook() {
        super(RENDERER);
    }

    @Override public void transform(ClassNode node, AssemblerConfig config) {
        for (MethodNode method : node.methods)
            if (method.name.equals("updateCameraAndRender") && method.desc.equals("(FJ)V") && install(method)) return;
        System.out.println("[ATW Overlay] No unique world pass: marks in the world stay away while shaders are on");
    }

    static boolean install(MethodNode method) {
        MethodInsnNode world = null;
        for (AbstractInsnNode insn : method.instructions) {
            if (!(insn instanceof MethodInsnNode call)) continue;
            if (call.owner.equals(BRIDGE)) return false;
            if (call.owner.equals(RENDERER) && call.name.equals("renderWorld") && call.desc.equals("(FJ)V")) {
                if (world != null) return false;
                world = call;
            }
        }
        if (world == null) return false;
        // Both take no arguments and leave the operand stack and frames unchanged.
        method.instructions.insertBefore(world, new MethodInsnNode(Opcodes.INVOKESTATIC, BRIDGE, "before", "()V", false));
        method.instructions.insert(world, new MethodInsnNode(Opcodes.INVOKESTATIC, BRIDGE, "draw", "()V", false));
        return true;
    }
}
