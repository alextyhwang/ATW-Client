package com.atw.renderboost.hook;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

class LoadHookTest implements Opcodes {
    private static ClassNode type(String name) { ClassNode node = new ClassNode(); node.version = V1_8; node.name = name; node.superName = "java/lang/Object"; return node; }
    private static MethodNode method(ClassNode in, String name, String desc, AbstractInsnNode... body) {
        MethodNode method = new MethodNode(ACC_PUBLIC, name, desc, null, null);
        for (AbstractInsnNode insn : body) method.instructions.add(insn);
        in.methods.add(method);
        return method;
    }
    private static List<String> names(MethodNode method) {
        List<String> names = new ArrayList<>();
        for (AbstractInsnNode insn : method.instructions) if (insn instanceof MethodInsnNode) names.add(((MethodInsnNode) insn).name); else if (insn instanceof FieldInsnNode) names.add("." + ((FieldInsnNode) insn).name);
        return names;
    }

    @Test void aPlaceThatMovesIsToBeBuilt() {
        ClassNode node = type(LoadHook.PIECE);
        fields(node, "setTileEntities", "Ljava/util/Set;", "needsUpdate", "Z", "playerUpdate", "Z", "compileTask", "L" + LoadHook.TASK + ";");
        MethodNode moved = method(node, "setPosition", "(Lnet/minecraft/util/BlockPos;)V", new InsnNode(NOP), new InsnNode(RETURN)), marked = method(node, "setNeedsUpdate", "(Z)V", new InsnNode(RETURN));
        assertEquals(3, LoadHook.change(node));
        assertEquals("[moved, .needsUpdate]", names(moved).toString());
        assertEquals("[marked, .playerUpdate, marked]", names(marked).toString());
        assertTrue(node.interfaces.contains("com/atw/renderboost/load/LoadPiece"));
    }

    @Test void theOldChunkIsHandedOver() {
        ClassNode node = type(LoadHook.CHUNKS);
        fields(node, "chunkListing", "Ljava/util/List;");
        MethodNode load = method(node, "loadChunk", "(II)Lnet/minecraft/world/chunk/Chunk;", new InsnNode(ACONST_NULL), new InsnNode(ARETURN));
        load.maxLocals = 3;
        assertEquals(1, LoadHook.change(node));
        assertEquals("[provideChunk, .chunkListing, replaced]", names(load).toString());
    }

    @Test void theBuildersGetMoreAndTheSearchSeesThroughAir() {
        ClassNode node = type(LoadHook.ALL);
        fields(node, "chunksToUpdate", "Ljava/util/Set;", "renderDispatcher", "L" + LoadHook.BUILDERS + ";", "displayListEntitiesDirty", "Z");
        MethodNode update = method(node, "$weave_potentialConflict$updateChunks", "(J)V", new VarInsnNode(LLOAD, 1), new MethodInsnNode(INVOKEVIRTUAL, "D", "runChunkUploads", "(J)Z", false), new InsnNode(POP), later(), new InsnNode(POP),
                new MethodInsnNode(INVOKESTATIC, "net/optifine/Config", "getUpdatesPerFrame", "()I", false), new InsnNode(POP), later(), new InsnNode(POP), new InsnNode(RETURN));
        MethodNode setup = method(node, "setupTerrain", "()V", new VarInsnNode(ALOAD, 1), new FieldInsnNode(GETFIELD, LoadHook.PIECE, "compiledChunk", "L" + LoadHook.BUILT + ";"), new InsnNode(POP),
                new MethodInsnNode(INVOKEVIRTUAL, LoadHook.ALL, "clearRenderInfos", "()V", false), new VarInsnNode(ALOAD, 1), new FieldInsnNode(GETFIELD, LoadHook.PIECE, "compiledChunk", "L" + LoadHook.BUILT + ";"), new VarInsnNode(ASTORE, 2),
                new VarInsnNode(ALOAD, 3), new VarInsnNode(ALOAD, 2), new MethodInsnNode(INVOKEVIRTUAL, LoadHook.BUILDERS, "updateChunkNow", "(L" + LoadHook.PIECE + ";)Z", false), new InsnNode(POP), new InsnNode(RETURN));
        MethodNode clouds = method(node, "updateClouds", "()V", new InsnNode(RETURN));
        assertEquals(5, LoadHook.change(node));
        assertEquals("[until, runChunkUploads, updateChunkLater, getUpdatesPerFrame, .chunksToUpdate, .renderDispatcher, pace, later, done]", names(update).toString());
        assertEquals("[owed, .displayListEntitiesDirty, .compiledChunk, clearRenderInfos, search, reached, build]", names(setup).toString());
        assertEquals("[.renderDispatcher, hand]", names(clouds).toString());
    }

    private static MethodInsnNode later() { return new MethodInsnNode(INVOKEVIRTUAL, LoadHook.BUILDERS, "updateChunkLater", "(L" + LoadHook.PIECE + ";)Z", false); }

    private static void fields(ClassNode node, String... namesAndTypes) {
        for (int i = 0; i < namesAndTypes.length; i += 2) node.fields.add(new FieldNode(ACC_PUBLIC, namesAndTypes[i], namesAndTypes[i + 1], null, null));
    }

    @Test void withoutItsFieldAPartStepsAside() {
        ClassNode chunks = type(LoadHook.CHUNKS), piece = type(LoadHook.PIECE);
        method(chunks, "loadChunk", "(II)Lnet/minecraft/world/chunk/Chunk;", new InsnNode(ACONST_NULL), new InsnNode(ARETURN));
        method(piece, "setPosition", "(Lnet/minecraft/util/BlockPos;)V", new InsnNode(RETURN));
        assertEquals(0, LoadHook.change(chunks));
        assertEquals(0, LoadHook.change(piece));
    }

    @Test void anotherOptiFineStaysAsItIs() {
        ClassNode node = type(LoadHook.ALL);
        method(node, "updateChunks", "(J)V", new InsnNode(RETURN));
        method(node, "setupTerrain", "()V", new InsnNode(RETURN));
        assertEquals(0, LoadHook.change(node));
    }
}
