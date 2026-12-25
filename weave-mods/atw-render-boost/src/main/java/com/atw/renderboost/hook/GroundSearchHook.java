package com.atw.renderboost.hook;

import static com.atw.renderboost.hook.HookSupport.*;

import java.util.HashMap;
import java.util.Map;
import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Lets {@link com.atw.renderboost.ground.GroundSearch} answer what ground is in view, and tells it when that changes. Every class is checked before anything in it is changed. */
public final class GroundSearchHook extends Hook implements Opcodes {
    static final String PIECE = "net/minecraft/client/renderer/chunk/RenderChunk", WORLD = "net/minecraft/client/renderer/RenderGlobal", CAMERA = "net/minecraft/client/renderer/culling/Frustum", PLANES = "net/minecraft/client/renderer/culling/ClippingHelper";
    private static final String OURS = "com/atw/renderboost/ground/", INFO = "Lnet/minecraft/client/renderer/RenderGlobal$ContainerLocalRenderInformation;";
    private static volatile int ready;

    public GroundSearchHook() { super(PIECE, WORLD, CAMERA, PLANES); }

    /** Piece, camera and planes are ours. They load one by one, so RenderGlobal asks each time. */
    public static boolean ready() { return ready == 7; }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        if ("false".equals(System.getProperty("atw.ground.search"))) return;
        if (!change(node)) { System.out.println("[ATW Render Boost] Ground search left to OptiFine: " + node.name + " is another one"); return; }
        ready |= node.name.equals(PIECE) ? 1 : node.name.equals(CAMERA) ? 2 : node.name.equals(PLANES) ? 4 : 0;
        cfg.computeFrames();
    }

    static boolean change(ClassNode node) {
        Map<String, String> has = new HashMap<>();
        for (FieldNode field : node.fields) if ((field.access & ACC_STATIC) == 0) has.put(field.name, field.desc);
        if (node.name.equals(PIECE)) {
            if (!INFO.equals(has.get("renderInfo")) || writes(node, "compiledChunk") < 2 || writes(node, "position") < 1 || writes(node, "needsUpdate") < 1) return false;
            told(node);
            get(node, "atw$info", "renderInfo", "Ljava/lang/Object;", INFO);
            MethodNode chunk = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC, "atw$chunk", "()Lnet/minecraft/world/chunk/Chunk;", null, null);
            chunk.instructions.add(new VarInsnNode(ALOAD, 0));
            chunk.instructions.add(new MethodInsnNode(INVOKEVIRTUAL, PIECE, "getChunk", "()Lnet/minecraft/world/chunk/Chunk;", false));
            chunk.instructions.add(new InsnNode(ARETURN));
            chunk.maxStack = chunk.maxLocals = 1;
            node.methods.add(chunk);
            node.interfaces.add(OURS + "GroundPlace");
            return true;
        }
        if (node.name.equals(CAMERA)) {
            if (!("L" + PLANES + ";").equals(has.get("clippingHelper")) || !"D".equals(has.get("xPosition")) || !"D".equals(has.get("yPosition")) || !"D".equals(has.get("zPosition"))) return false;
            MethodNode planes = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC, "atw$planes", "()L" + OURS + "GroundPlanes;", null, null);
            planes.instructions.add(new VarInsnNode(ALOAD, 0));
            planes.instructions.add(new FieldInsnNode(GETFIELD, CAMERA, "clippingHelper", "L" + PLANES + ";"));
            planes.instructions.add(new TypeInsnNode(CHECKCAST, OURS + "GroundPlanes"));
            planes.instructions.add(new InsnNode(ARETURN));
            planes.maxStack = planes.maxLocals = 1;
            node.methods.add(planes);
            get(node, "atw$x", "xPosition", "D");
            get(node, "atw$y", "yPosition", "D");
            get(node, "atw$z", "zPosition", "D");
            node.interfaces.add(OURS + "GroundCamera");
            return true;
        }
        if (node.name.equals(PLANES)) {
            if (!"[[F".equals(has.get("frustum")) || !"Z".equals(has.get("disabled"))) return false;
            get(node, "atw$frustum", "frustum", "[[F");
            get(node, "atw$off", "disabled", "Z");
            node.interfaces.add(OURS + "GroundPlanes");
            return true;
        }
        return search(node, has);
    }

    /** Tells the search when a piece got other openings or another place. */
    private static void told(ClassNode node) {
        for (MethodNode method : node.methods) for (AbstractInsnNode insn : method.instructions.toArray()) {
            if (insn.getOpcode() != PUTFIELD || !((FieldInsnNode) insn).owner.equals(PIECE)) continue;
            String field = ((FieldInsnNode) insn).name;
            if (field.equals("compiledChunk")) {
                // Stack: piece, new. Before the write the old one is read, after it both are compared.
                InsnList before = new InsnList(), after = new InsnList();
                String compiled = "Lnet/minecraft/client/renderer/chunk/CompiledChunk;";
                int was = method.maxLocals, now = was + 1;
                method.maxLocals += 2;
                before.add(new VarInsnNode(ASTORE, now));
                before.add(new InsnNode(DUP));
                before.add(new FieldInsnNode(GETFIELD, PIECE, "compiledChunk", compiled));
                before.add(new VarInsnNode(ASTORE, was));
                before.add(new VarInsnNode(ALOAD, now));
                after.add(new VarInsnNode(ALOAD, was));
                after.add(new VarInsnNode(ALOAD, now));
                after.add(new MethodInsnNode(INVOKESTATIC, OURS + "GroundSearch", "compiled", "(" + compiled + compiled + ")V", false));
                method.instructions.insertBefore(insn, before);
                method.instructions.insert(insn, after);
            } else if (field.equals("position")) {
                method.instructions.insert(insn, new MethodInsnNode(INVOKESTATIC, OURS + "GroundSearch", "moved", "()V", false));
            } else if (field.equals("needsUpdate")) {
                InsnList after = new InsnList();
                after.add(new VarInsnNode(ALOAD, 0));
                after.add(new MethodInsnNode(INVOKESTATIC, OURS + "GroundSearch", "touched", "(L" + PIECE + ";)V", false));
                method.instructions.insert(insn, after);
            }
        }
    }

    private static int writes(ClassNode node, String field) {
        int count = 0;
        for (MethodNode method : node.methods) for (AbstractInsnNode insn : method.instructions.toArray())
            if (insn.getOpcode() == PUTFIELD && ((FieldInsnNode) insn).owner.equals(PIECE) && ((FieldInsnNode) insn).name.equals(field)) count++;
        return count;
    }

    /** Ours in place of OptiFine's search, where that one begins: lists out of date, not the shadow's turn. */
    private static boolean search(ClassNode node, Map<String, String> has) {
        String list = "Ljava/util/List;", grid = "Lnet/minecraft/client/renderer/ViewFrustum;";
        if (!grid.equals(has.get("viewFrustum")) || !"I".equals(has.get("renderDistanceChunks")) || !"I".equals(has.get("renderDistanceSq"))
                || !list.equals(has.get("renderInfos")) || !list.equals(has.get("renderInfosEntities")) || !list.equals(has.get("renderInfosTileEntities"))) return false;
        MethodNode setup = null, clear = null, other = null;
        for (MethodNode method : node.methods) {
            if (named(method.name, "setupTerrain") && method.desc.equals("(Lnet/minecraft/entity/Entity;DLnet/minecraft/client/renderer/culling/ICamera;IZ)V")) setup = method;
            if (named(method.name, "clearRenderInfos") && method.desc.equals("()V")) clear = method;
            if (named(method.name, "setWorldAndLoadRenderers") && method.desc.equals("(Lnet/minecraft/client/multiplayer/WorldClient;)V")) other = method;
        }
        if (setup == null || clear == null || other == null) return false;
        AbstractInsnNode seam = null;
        LabelNode end = null;
        int highest = -1;
        for (AbstractInsnNode insn : setup.instructions.toArray()) {
            if (insn.getOpcode() == INVOKESTATIC && ((MethodInsnNode) insn).name.equals("getMaxChunkY") && real(insn.getNext()).getOpcode() == ISTORE) highest = ((VarInsnNode) real(insn.getNext())).var;
            if (insn.getOpcode() != PUTFIELD || !((FieldInsnNode) insn).name.equals("displayListEntitiesDirty")) continue;
            AbstractInsnNode zero = back(insn), self = back(zero), jump = back(self);
            if (zero.getOpcode() != ICONST_0 || self.getOpcode() != ALOAD || jump.getOpcode() != IFNE) continue;
            if (seam != null) return false;
            seam = self;
            end = ((JumpInsnNode) jump).label;
        }
        if (seam == null || highest < 0) return false;
        LabelNode theirs = new LabelNode();
        InsnList ask = new InsnList();
        ask.add(new MethodInsnNode(INVOKESTATIC, "com/atw/renderboost/hook/GroundSearchHook", "ready", "()Z", false));
        ask.add(new JumpInsnNode(IFEQ, theirs));
        ask.add(new VarInsnNode(ALOAD, 0));
        ask.add(new VarInsnNode(ALOAD, 1));
        ask.add(new VarInsnNode(DLOAD, 2));
        ask.add(new VarInsnNode(ALOAD, 4));
        ask.add(new VarInsnNode(ILOAD, highest));
        ask.add(new VarInsnNode(ILOAD, 6));
        ask.add(new MethodInsnNode(INVOKESTATIC, OURS + "GroundSearch", "run", "(L" + OURS + "GroundWorld;Lnet/minecraft/entity/Entity;DLjava/lang/Object;IZ)Z", false));
        ask.add(new JumpInsnNode(IFEQ, theirs));
        ask.add(new VarInsnNode(ALOAD, 0));
        ask.add(new InsnNode(ICONST_0));
        ask.add(new FieldInsnNode(PUTFIELD, WORLD, "displayListEntitiesDirty", "Z"));
        ask.add(new JumpInsnNode(GOTO, end));
        ask.add(theirs);
        setup.instructions.insertBefore(seam, ask);
        other.instructions.insert(new MethodInsnNode(INVOKESTATIC, OURS + "GroundSearch", "forget", "()V", false));
        get(node, "atw$grid", "viewFrustum", grid);
        get(node, "atw$distance", "renderDistanceChunks", "I");
        get(node, "atw$distanceSquared", "renderDistanceSq", "I");
        get(node, "atw$infos", "renderInfos", list);
        get(node, "atw$entities", "renderInfosEntities", list);
        get(node, "atw$tiles", "renderInfosTileEntities", list);
        MethodNode empty = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC, "atw$clear", "()V", null, null);
        empty.instructions.add(new VarInsnNode(ALOAD, 0));
        empty.instructions.add(new MethodInsnNode((clear.access & ACC_PRIVATE) != 0 ? INVOKESPECIAL : INVOKEVIRTUAL, WORLD, clear.name, "()V", false));
        empty.instructions.add(new InsnNode(RETURN));
        empty.maxStack = empty.maxLocals = 1;
        node.methods.add(empty);
        node.interfaces.add(OURS + "GroundWorld");
        return true;
    }
}
