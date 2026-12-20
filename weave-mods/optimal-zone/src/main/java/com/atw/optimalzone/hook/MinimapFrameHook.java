package com.atw.optimalzone.hook;

import net.weavemc.api.Hook;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Keep Lunar's cached HUD intact. The game framebuffer is still bound here. */
public final class MinimapFrameHook extends Hook {
    private static final String BRIDGE = "com/atw/optimalzone/render/MinimapFrames";

    public MinimapFrameHook() {
        super("net/minecraft/client/Minecraft");
    }

    @Override public void transform(ClassNode node, AssemblerConfig config) {
        if ("false".equalsIgnoreCase(System.getProperty("atwoverlay.frameMap"))) return;
        for (MethodNode method : node.methods) {
            if (!method.name.equals("runGameLoop") || !method.desc.equals("()V")) continue;
            if (install(method)) System.out.println("[ATW Overlay] Installed per-frame minimap");
            else System.out.println("[ATW Overlay] No unique camera pass, retaining HUD minimap");
            return;
        }
    }

    static boolean install(MethodNode method) {
        MethodInsnNode camera = null;
        for (AbstractInsnNode insn : method.instructions) {
            if (!(insn instanceof MethodInsnNode call)) continue;
            if (call.owner.equals(BRIDGE)) return false;
            if (call.getOpcode() == Opcodes.INVOKEVIRTUAL
                    && call.owner.equals("net/minecraft/client/renderer/EntityRenderer")
                    && call.name.equals("updateCameraAndRender") && call.desc.equals("(FJ)V")) {
                if (camera != null) return false;
                camera = call;
            }
        }
        if (camera == null) return false;
        // Both callbacks take no arguments and leave the operand stack and frames unchanged.
        method.instructions.insertBefore(camera, new MethodInsnNode(Opcodes.INVOKESTATIC, BRIDGE, "begin", "()V", false));
        method.instructions.insert(camera, new MethodInsnNode(Opcodes.INVOKESTATIC, BRIDGE, "draw", "()V", false));
        return true;
    }
}
