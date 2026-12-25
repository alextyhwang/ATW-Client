package com.atw.renderboost.hook;

import static com.atw.renderboost.hook.HookSupport.*;

import java.util.HashMap;
import java.util.Map;
import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Hands the ground's layers to {@link com.atw.renderboost.ground.Ground}. Each class is changed only when it has the members Ground reads. */
public final class GroundHook extends Hook implements Opcodes {
    static final String LIST = "net/minecraft/client/renderer/VboRenderList", PIECE = "net/minecraft/client/renderer/chunk/RenderChunk", BUFFER = "net/minecraft/client/renderer/vertex/VertexBuffer";
    static final String MESH = "net/minecraft/client/renderer/WorldRenderer", UPLOAD = "net/minecraft/client/renderer/VertexBufferUploader";
    private static final String OURS = "com/atw/renderboost/ground/", REGION = "Lnet/optifine/render/VboRegion;", RANGE = "Lnet/optifine/render/VboRange;";
    static final boolean ON = !"false".equals(System.getProperty("atw.renderboost.ground"));
    private static volatile int ready;

    public GroundHook() { super(BUFFER, PIECE, LIST, MESH, UPLOAD); }

    /** Buffer, piece and list are ours. They load one by one, so the list asks for each layer. */
    public static boolean ready() { return (ready & 7) == 7; }

    /** Quads are sorted only when buffer, piece, builder and upload all know about it. */
    public static boolean sorts() { return (ready & 27) == 27; }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        if (!ON) return;
        if (!change(node)) { System.out.println("[ATW Render Boost] Ground left as it is: " + node.name + " is another one"); return; }
        ready |= node.name.equals(BUFFER) ? 1 : node.name.equals(PIECE) ? 2 : node.name.equals(LIST) ? 4 : node.name.equals(MESH) ? 8 : node.name.equals(UPLOAD) ? 16 : 0;
        cfg.computeFrames();
    }

    static boolean change(ClassNode node) {
        Map<String, String> has = new HashMap<>();
        for (FieldNode field : node.fields) if ((field.access & ACC_STATIC) == 0) has.put(field.name, field.desc);
        if (node.name.equals(BUFFER)) {
            if (!REGION.equals(has.get("vboRegion")) || !RANGE.equals(has.get("vboRange")) || !"I".equals(has.get("drawMode"))) return false;
            get(node, "atw$region", "vboRegion", REGION);
            get(node, "atw$range", "vboRange", RANGE);
            get(node, "atw$mode", "drawMode", "I");
            keep(node);
            node.interfaces.add(OURS + "GroundPart");
            return true;
        }
        if (node.name.equals(PIECE)) {
            String buffers = "[L" + BUFFER + ";";
            if (!"I".equals(has.get("regionX")) || !"I".equals(has.get("regionZ")) || !buffers.equals(has.get("vertexBuffers"))) return false;
            // Both calls are left out when the piece is built by another way; then nothing is sorted.
            for (MethodNode method : node.methods) if (named(method.name, "postRenderBlocks") && method.desc.equals("(Lnet/minecraft/util/EnumWorldBlockLayer;FFFL" + MESH + ";Lnet/minecraft/client/renderer/chunk/CompiledChunk;)V"))
                for (AbstractInsnNode insn : method.instructions.toArray()) if (insn.getOpcode() == RETURN) {
                    InsnList sort = new InsnList();
                    sort.add(new MethodInsnNode(INVOKESTATIC, "com/atw/renderboost/hook/GroundHook", "sorts", "()Z", false));
                    LabelNode no = new LabelNode();
                    sort.add(new JumpInsnNode(IFEQ, no));
                    sort.add(new VarInsnNode(ALOAD, 5));
                    sort.add(new VarInsnNode(ALOAD, 1));
                    sort.add(new MethodInsnNode(INVOKEVIRTUAL, "net/minecraft/util/EnumWorldBlockLayer", "ordinal", "()I", false));
                    sort.add(new MethodInsnNode(INVOKESTATIC, OURS + "GroundSides", "sort", "(L" + MESH + ";I)V", false));
                    sort.add(no);
                    method.instructions.insertBefore(insn, sort);
                }
            get(node, "atw$regionX", "regionX", "I");
            get(node, "atw$regionZ", "regionZ", "I");
            MethodNode part = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC, "atw$part", "(I)L" + OURS + "GroundPart;", null, null);
            part.instructions.add(new VarInsnNode(ALOAD, 0));
            part.instructions.add(new FieldInsnNode(GETFIELD, PIECE, "vertexBuffers", buffers));
            part.instructions.add(new VarInsnNode(ILOAD, 1));
            part.instructions.add(new InsnNode(AALOAD));
            part.instructions.add(new TypeInsnNode(CHECKCAST, OURS + "GroundPart"));
            part.instructions.add(new InsnNode(ARETURN));
            part.maxStack = part.maxLocals = 2;
            node.methods.add(part);
            node.interfaces.add(OURS + "GroundPiece");
            return true;
        }
        if (node.name.equals(MESH)) {
            keep(node);
            node.interfaces.add(OURS + "GroundMesh");
            return true;
        }
        if (node.name.equals(UPLOAD)) {
            if (!("L" + BUFFER + ";").equals(has.get("vertexBuffer"))) return false;
            for (MethodNode method : node.methods) if (method.name.equals("draw") && method.desc.equals("(L" + MESH + ";)V")) {
                InsnList hand = new InsnList();
                LabelNode no = new LabelNode();
                hand.add(new MethodInsnNode(INVOKESTATIC, "com/atw/renderboost/hook/GroundHook", "sorts", "()Z", false));
                hand.add(new JumpInsnNode(IFEQ, no));
                hand.add(new VarInsnNode(ALOAD, 0));
                hand.add(new FieldInsnNode(GETFIELD, UPLOAD, "vertexBuffer", "L" + BUFFER + ";"));
                hand.add(new VarInsnNode(ALOAD, 1));
                hand.add(new MethodInsnNode(INVOKESTATIC, OURS + "GroundSides", "hand", "(Ljava/lang/Object;L" + MESH + ";)V", false));
                hand.add(no);
                method.instructions.insert(hand);
                return true;
            }
            return false;
        }
        MethodNode layer = null, pointers = null;
        for (MethodNode method : node.methods) {
            if (named(method.name, "renderChunkLayer") && method.desc.equals("(Lnet/minecraft/util/EnumWorldBlockLayer;)V")) layer = method;
            if (named(method.name, "setupArrayPointers") && method.desc.equals("()V")) pointers = method;
        }
        if (layer == null || pointers == null || !"D".equals(has.get("viewEntityX")) || !"D".equals(has.get("viewEntityY")) || !"D".equals(has.get("viewEntityZ"))) return false;
        get(node, "atw$x", "viewEntityX", "D");
        get(node, "atw$y", "viewEntityY", "D");
        get(node, "atw$z", "viewEntityZ", "D");
        get(node, "atw$pieces", "renderChunks", "Ljava/util/List;");
        MethodNode set = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC, "atw$pointers", "()V", null, null);
        set.instructions.add(new VarInsnNode(ALOAD, 0));
        set.instructions.add(new MethodInsnNode((pointers.access & ACC_PRIVATE) != 0 ? INVOKESPECIAL : INVOKEVIRTUAL, LIST, pointers.name, "()V", false));
        set.instructions.add(new InsnNode(RETURN));
        set.maxStack = set.maxLocals = 1;
        node.methods.add(set);
        node.interfaces.add(OURS + "GroundList");
        LabelNode theirs = new LabelNode();
        InsnList head = new InsnList();
        head.add(new MethodInsnNode(INVOKESTATIC, "com/atw/renderboost/hook/GroundHook", "ready", "()Z", false));
        head.add(new JumpInsnNode(IFEQ, theirs));
        head.add(new VarInsnNode(ALOAD, 0));
        head.add(new VarInsnNode(ALOAD, 1));
        head.add(new MethodInsnNode(INVOKEVIRTUAL, "net/minecraft/util/EnumWorldBlockLayer", "ordinal", "()I", false));
        head.add(new MethodInsnNode(INVOKESTATIC, OURS + "Ground", "draw", "(L" + OURS + "GroundList;I)Z", false));
        head.add(new JumpInsnNode(IFEQ, theirs));
        head.add(new InsnNode(RETURN));
        head.add(theirs);
        layer.instructions.insert(head);
        return true;
    }

    /** A place for how the quads are sorted, with a way in and out. */
    private static void keep(ClassNode node) {
        String sides = "L" + OURS + "GroundSides;";
        node.fields.add(new FieldNode(ACC_PUBLIC | ACC_SYNTHETIC, "atw$sorted", sides, null, null));
        get(node, "atw$sides", "atw$sorted", sides);
        MethodNode set = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC, "atw$sides", "(" + sides + ")V", null, null);
        set.instructions.add(new VarInsnNode(ALOAD, 0));
        set.instructions.add(new VarInsnNode(ALOAD, 1));
        set.instructions.add(new FieldInsnNode(PUTFIELD, node.name, "atw$sorted", sides));
        set.instructions.add(new InsnNode(RETURN));
        set.maxStack = set.maxLocals = 2;
        node.methods.add(set);
    }

}
