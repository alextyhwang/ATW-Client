package com.atw.renderboost.hook;

import static com.atw.renderboost.hook.HookSupport.*;

import com.atw.renderboost.load.Loading;
import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** The places in Minecraft, OptiFine and their search for ground in view that {@link Loading} looks after. Each part stays as it is where the code is another one. */
public final class LoadHook extends Hook implements Opcodes {
    static final String PIECE = "net/minecraft/client/renderer/chunk/RenderChunk", BUILT = "net/minecraft/client/renderer/chunk/CompiledChunk", ALL = "net/minecraft/client/renderer/RenderGlobal",
            CHUNKS = "net/minecraft/client/multiplayer/ChunkProviderClient", CHUNK = "net/minecraft/world/chunk/Chunk", BUILDERS = "net/minecraft/client/renderer/chunk/ChunkRenderDispatcher",
            TASK = "net/minecraft/client/renderer/chunk/ChunkCompileTaskGenerator";
    private static final String OURS = "com/atw/renderboost/load/", SETS = "Ljava/util/Set;";

    public LoadHook() { super(PIECE, ALL, CHUNKS); }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        int done = change(node);
        int wanted = node.name.equals(ALL) ? 5 : node.name.equals(PIECE) ? 3 : 1;
        if (done < wanted) System.out.println("[ATW Render Boost] Loading of the ground: " + done + " of " + wanted + " places found in " + node.name);
        if (done > 0) cfg.computeFrames();
    }

    static int change(ClassNode node) {
        int done = 0;
        for (MethodNode method : node.methods.toArray(new MethodNode[0])) {
            if (node.name.equals(PIECE) && named(method.name, "setPosition") && method.desc.equals("(Lnet/minecraft/util/BlockPos;)V") && has(node, "needsUpdate", "Z") && Loading.on("place")) {
                for (AbstractInsnNode insn : method.instructions.toArray()) if (insn.getOpcode() == RETURN) {
                    InsnList mark = new InsnList();
                    mark.add(new VarInsnNode(ALOAD, 0));
                    mark.add(new MethodInsnNode(INVOKESTATIC, OURS + "Loading", "moved", "(L" + PIECE + ";)V", false));
                    mark.add(new VarInsnNode(ALOAD, 0));
                    mark.add(new InsnNode(ICONST_1));
                    mark.add(new FieldInsnNode(PUTFIELD, PIECE, "needsUpdate", "Z"));
                    method.instructions.insertBefore(insn, mark);
                }
                done++;
            }
            if (node.name.equals(PIECE) && named(method.name, "setNeedsUpdate") && method.desc.equals("(Z)V")) {
                InsnList told = new InsnList();
                LabelNode no = new LabelNode();
                told.add(new VarInsnNode(ILOAD, 1));
                told.add(new JumpInsnNode(IFEQ, no));
                told.add(new VarInsnNode(ALOAD, 0));
                told.add(new MethodInsnNode(INVOKESTATIC, OURS + "Loading", "marked", "(L" + PIECE + ";)V", false));
                told.add(no);
                method.instructions.insert(told);
                done += has(node, "playerUpdate", "Z") ? own(method) + 1 : 1;
            }
            if (node.name.equals(CHUNKS) && named(method.name, "loadChunk") && method.desc.equals("(II)L" + CHUNK + ";") && has(node, "chunkListing", "Ljava/util/List;")) { again(node, method); done++; }
            if (node.name.equals(ALL) && named(method.name, "updateChunks") && method.desc.equals("(J)V") && has(node, "chunksToUpdate", SETS) && has(node, "renderDispatcher", "L" + BUILDERS + ";")) done += pace(method);
            if (node.name.equals(ALL) && named(method.name, "setupTerrain") && has(node, "displayListEntitiesDirty", "Z")) done += search(method) + collected(method);
            if (node.name.equals(ALL) && named(method.name, "updateClouds") && method.desc.equals("()V") && has(node, "renderDispatcher", "L" + BUILDERS + ";")) {
                InsnList hand = new InsnList();
                hand.add(new VarInsnNode(ALOAD, 0));
                hand.add(new FieldInsnNode(GETFIELD, ALL, "renderDispatcher", "L" + BUILDERS + ";"));
                hand.add(new MethodInsnNode(INVOKESTATIC, OURS + "OwnBlocks", "hand", "(L" + BUILDERS + ";)V", false));
                method.instructions.insert(hand);
                done++;
            }
        }
        if (node.name.equals(PIECE)) for (FieldNode field : node.fields) if (field.name.equals("setTileEntities") && field.desc.equals(SETS) && has(node, "compileTask", "L" + TASK + ";")) {
            get(node, "atw$always", "setTileEntities", SETS);
            get(node, "atw$task", "compileTask", "L" + TASK + ";");
            node.interfaces.add(OURS + "LoadPiece");
        }
        return done;
    }

    private static boolean has(ClassNode node, String name, String desc) {
        for (FieldNode field : node.fields) if (field.name.equals(name) && field.desc.equals(desc)) return true;
        return false;
    }

    /** The chunk that was there before, asked for at the start and handed over at the end. */
    private static void again(ClassNode node, MethodNode method) {
        int old = method.maxLocals++;
        InsnList head = new InsnList();
        head.add(new VarInsnNode(ALOAD, 0));
        head.add(new VarInsnNode(ILOAD, 1));
        head.add(new VarInsnNode(ILOAD, 2));
        head.add(new MethodInsnNode(INVOKEVIRTUAL, node.name, "provideChunk", "(II)L" + CHUNK + ";", false));
        head.add(new VarInsnNode(ASTORE, old));
        method.instructions.insert(head);
        for (AbstractInsnNode insn : method.instructions.toArray()) if (insn.getOpcode() == ARETURN) {
            InsnList tail = new InsnList();
            tail.add(new VarInsnNode(ALOAD, old));
            tail.add(new VarInsnNode(ALOAD, 0));
            tail.add(new FieldInsnNode(GETFIELD, node.name, "chunkListing", "Ljava/util/List;"));
            tail.add(new MethodInsnNode(INVOKESTATIC, OURS + "Loading", "replaced", "(L" + CHUNK + ";L" + CHUNK + ";Ljava/util/List;)L" + CHUNK + ";", false));
            method.instructions.insertBefore(insn, tail);
        }
    }

    /** How many pieces go to the builders in a frame, and how long finished ones may take. */
    private static int pace(MethodNode method) {
        int done = 0;
        for (AbstractInsnNode insn : method.instructions.toArray()) {
            if (!(insn instanceof MethodInsnNode)) continue;
            MethodInsnNode call = (MethodInsnNode) insn;
            if (call.name.equals("getUpdatesPerFrame") && call.desc.equals("()I")) {
                InsnList more = new InsnList();
                more.add(new VarInsnNode(ALOAD, 0));
                more.add(new FieldInsnNode(GETFIELD, ALL, "chunksToUpdate", SETS));
                more.add(new VarInsnNode(ALOAD, 0));
                more.add(new FieldInsnNode(GETFIELD, ALL, "renderDispatcher", "L" + BUILDERS + ";"));
                more.add(new MethodInsnNode(INVOKESTATIC, OURS + "Loading", "pace", "(I" + SETS + "Ljava/lang/Object;)I", false));
                method.instructions.insert(insn, more);
                done = 1;
            }
            // The last of its two calls, where the pieces in view are handed out.
            if (done == 1 && call.name.equals("updateChunkLater") && call.desc.equals("(L" + PIECE + ";)Z"))
                method.instructions.set(insn, new MethodInsnNode(INVOKESTATIC, OURS + "SpareTime", "later", "(L" + BUILDERS + ";L" + PIECE + ";)Z", false));
            if (call.name.equals("runChunkUploads") && call.desc.equals("(J)Z")) method.instructions.insertBefore(insn, new MethodInsnNode(INVOKESTATIC, OURS + "Loading", "until", "(J)J", false));
        }
        if (done == 1) for (AbstractInsnNode insn : method.instructions.toArray()) if (insn.getOpcode() == RETURN) method.instructions.insertBefore(insn, new MethodInsnNode(INVOKESTATIC, OURS + "SpareTime", "done", "()V", false));
        return done;
    }

    /** Once a piece is marked, OptiFine knows whether the player did it. That is told in every case: what was begun for the piece before is void. */
    private static int own(MethodNode method) {
        for (AbstractInsnNode insn : method.instructions.toArray()) if (insn.getOpcode() == RETURN) {
            InsnList told = new InsnList();
            LabelNode no = new LabelNode();
            told.add(new VarInsnNode(ILOAD, 1));
            told.add(new JumpInsnNode(IFEQ, no));
            told.add(new VarInsnNode(ALOAD, 0));
            told.add(new VarInsnNode(ALOAD, 0));
            told.add(new FieldInsnNode(GETFIELD, PIECE, "playerUpdate", "Z"));
            told.add(new MethodInsnNode(INVOKESTATIC, OURS + "OwnBlocks", "marked", "(L" + PIECE + ";Z)V", false));
            told.add(no);
            method.instructions.insertBefore(insn, told);
        }
        return 1;
    }

    /** Where pieces with the player's own blocks are built at once, the one a helper began is collected. */
    private static int collected(MethodNode method) {
        int done = 0;
        for (AbstractInsnNode insn : method.instructions.toArray()) if (insn instanceof MethodInsnNode && ((MethodInsnNode) insn).owner.equals(BUILDERS) && ((MethodInsnNode) insn).name.equals("updateChunkNow")) {
            method.instructions.set(insn, new MethodInsnNode(INVOKESTATIC, OURS + "OwnBlocks", "build", "(L" + BUILDERS + ";L" + PIECE + ";)Z", false));
            done = 1;
        }
        return done;
    }

    /** In OptiFine's search each piece it takes from its line is asked for what was built of it, once, and that is kept in a variable. */
    private static int search(MethodNode method) {
        for (AbstractInsnNode insn : method.instructions.toArray()) {
            if (insn.getOpcode() != GETFIELD || !((FieldInsnNode) insn).owner.equals(PIECE) || !((FieldInsnNode) insn).name.equals("compiledChunk") || real(insn.getNext()).getOpcode() != ASTORE) continue;
            // The search begins where the list of the last one is emptied.
            for (AbstractInsnNode one = insn; one != null; one = one.getPrevious()) if (one instanceof MethodInsnNode && ((MethodInsnNode) one).name.equals("clearRenderInfos")) {
                method.instructions.insert(one, new MethodInsnNode(INVOKESTATIC, OURS + "Loading", "search", "()V", false));
                break;
            }
            method.instructions.set(insn, new MethodInsnNode(INVOKESTATIC, OURS + "Loading", "reached", "(L" + PIECE + ";)L" + BUILT + ";", false));
            InsnList head = new InsnList();
            LabelNode no = new LabelNode();
            head.add(new MethodInsnNode(INVOKESTATIC, OURS + "Loading", "owed", "()Z", false));
            head.add(new JumpInsnNode(IFEQ, no));
            head.add(new VarInsnNode(ALOAD, 0));
            head.add(new InsnNode(ICONST_1));
            head.add(new FieldInsnNode(PUTFIELD, ALL, "displayListEntitiesDirty", "Z"));
            head.add(no);
            method.instructions.insert(head);
            return 2;
        }
        return 0;
    }
}
