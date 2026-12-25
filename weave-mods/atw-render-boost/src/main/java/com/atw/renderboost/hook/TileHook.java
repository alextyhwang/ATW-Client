package com.atw.renderboost.hook;

import static com.atw.renderboost.hook.HookSupport.*;

import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Hands signs, banners and chests to {@link com.atw.renderboost.ground.StillTiles}: where RenderGlobal goes through them, and where the dispatcher would draw one. */
public final class TileHook extends Hook implements Opcodes {
    static final String WORLD = "net/minecraft/client/renderer/RenderGlobal", TILES = "net/minecraft/client/renderer/tileentity/TileEntityRendererDispatcher";
    private static final String OURS = "com/atw/renderboost/ground/StillTiles", TILE = "Lnet/minecraft/tileentity/TileEntity;";

    public TileHook() { super(WORLD, TILES); }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        if (!change(node)) System.out.println("[ATW Render Boost] Signs and chests left as they are: " + node.name + " is another one");
    }

    /** Each change alone does no harm: without the first nobody asks the second, without the second nothing is ever answered and all is drawn as before. */
    static boolean change(ClassNode node) { return node.name.equals(WORLD) ? world(node) : one(node); }

    private static boolean world(ClassNode node) {
        MethodInsnNode[] calls = new MethodInsnNode[2];
        int found = 0, ends = 0;
        MethodNode in = null;
        AbstractInsnNode end = null;
        for (MethodNode method : node.methods) if (named(method.name, "renderEntities")) for (AbstractInsnNode insn : method.instructions.toArray()) {
            if (!(insn instanceof MethodInsnNode)) continue;
            MethodInsnNode call = (MethodInsnNode) insn;
            if (call.owner.equals(TILES) && call.name.equals("renderTileEntity") && call.desc.equals("(" + TILE + "FI)V") && back(call).getOpcode() == ICONST_M1) {
                if (found == 2) return false;
                calls[found++] = call;
                in = method;
            } else if (named(call.name, "preRenderDamagedBlocks") && method == in) { end = call; ends++; }
        }
        if (found != 2 || ends != 1) return false;
        for (MethodInsnNode call : calls) {
            call.setOpcode(INVOKESTATIC);
            call.owner = OURS;
            call.name = "draw";
            call.desc = "(L" + TILES + ";" + TILE + "FI)V";
        }
        in.instructions.insertBefore(end, new MethodInsnNode(INVOKESTATIC, OURS, "close", "()V", false));
        return true;
    }

    private static boolean one(ClassNode node) {
        MethodInsnNode at = null;
        for (MethodNode method : node.methods) if (named(method.name, "renderTileEntity") && method.desc.equals("(" + TILE + "FI)V")) for (AbstractInsnNode insn : method.instructions.toArray()) {
            if (insn.getOpcode() != INVOKEVIRTUAL) continue;
            MethodInsnNode call = (MethodInsnNode) insn;
            // The first one. A second belongs to pictures that shine, which we leave alone.
            if (at == null && call.owner.equals(TILES) && named(call.name, "renderTileEntityAt") && call.desc.equals("(" + TILE + "DDDFI)V")) at = call;
        }
        if (at == null) return false;
        at.setOpcode(INVOKESTATIC);
        at.owner = OURS;
        at.name = "at";
        at.desc = "(L" + TILES + ";" + TILE + "DDDFI)V";
        return true;
    }
}
