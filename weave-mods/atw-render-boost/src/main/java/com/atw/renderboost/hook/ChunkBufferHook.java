package com.atw.renderboost.hook;

import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/**
 * Lean chunk-build buffers. Each RegionRenderCacheBuilder preallocates one
 * direct WorldRenderer buffer per block layer: 8 MB solid, 1 MB translucent and
 * 512 KB for each cutout layer, about 10 MB. Lunar's dispatcher keeps a pool
 * sized at roughly 30% of the heap (93 builders, 977 MB of direct memory with a
 * 3 GB heap, measured 2026-12-20), almost all of it empty.
 *
 * Start each buffer smaller instead. WorldRenderer.growBuffer enlarges a buffer
 * in 2 MB steps when a chunk needs more, and a grown buffer stays grown, so memory
 * follows what chunks actually use. For water and lava it does so only since
 * {@link BufferGrowHook}: without that one the sizes stay Minecraft's own. Builder
 * count and worker threads are unchanged. Disable with
 * -Datw.renderboost.leanChunkBuffers=false.
 */
public final class ChunkBufferHook extends Hook {
    static final String PROPERTY = "atw.renderboost.leanChunkBuffers";
    private static final String WORLD_RENDERER = "net/minecraft/client/renderer/WorldRenderer";

    public ChunkBufferHook() { super("net/minecraft/client/renderer/RegionRenderCacheBuilder"); }

    /** Vanilla initial size (ints) to lean initial size (ints). Lean sizes are never vanilla sizes, so a rerun is a no-op. */
    static int leanSize(int vanillaInts) {
        switch (vanillaInts) {
            case 2097152: return 393216; // solid: 8 MB -> 1.5 MB
            case 262144: return 98304;   // translucent: 1 MB -> 384 KB
            case 131072: return 49152;   // cutout, cutout_mipped: 512 KB -> 192 KB
            default: return vanillaInts;
        }
    }

    /** Called where a buffer is made. By then WorldRenderer is loaded, so it is known whether it can grow. */
    public static int size(int vanillaInts) { return BufferGrowHook.grows() ? leanSize(vanillaInts) : vanillaInts; }

    static boolean enabled() {
        return !"false".equalsIgnoreCase(System.getProperty(PROPERTY, "true"));
    }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        if (!enabled()) return;
        int changed = 0;
        for (MethodNode method : node.methods) {
            if (!"<init>".equals(method.name)) continue;
            for (AbstractInsnNode insn : method.instructions.toArray()) {
                if (!(insn instanceof LdcInsnNode) || !(((LdcInsnNode) insn).cst instanceof Integer)) continue;
                if (!constructsWorldRenderer(insn)) continue;
                int vanilla = (Integer) ((LdcInsnNode) insn).cst;
                if (leanSize(vanilla) != vanilla) {
                    method.instructions.insert(insn, new MethodInsnNode(Opcodes.INVOKESTATIC, "com/atw/renderboost/hook/ChunkBufferHook", "size", "(I)I", false));
                    changed++;
                }
            }
        }
        if (changed > 0) System.out.println("[ATW Render Boost] Lean chunk buffers: " + changed + " places found");
    }

    /** True when the next real instruction is new WorldRenderer(int). */
    private static boolean constructsWorldRenderer(AbstractInsnNode insn) {
        AbstractInsnNode next = insn.getNext();
        while (next != null && next.getOpcode() < 0) next = next.getNext();
        if (next == null || next.getOpcode() != Opcodes.INVOKESPECIAL) return false;
        MethodInsnNode call = (MethodInsnNode) next;
        return WORLD_RENDERER.equals(call.owner) && "<init>".equals(call.name) && "(I)V".equals(call.desc);
    }
}
