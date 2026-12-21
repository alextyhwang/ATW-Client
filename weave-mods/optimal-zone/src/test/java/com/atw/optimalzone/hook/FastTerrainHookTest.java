package com.atw.optimalzone.hook;

import net.minecraft.client.renderer.chunk.RenderChunk;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

class FastTerrainHookTest implements Opcodes {
    private static final String GLOBAL = "net/minecraft/client/renderer/RenderGlobal";
    private static final String CHUNK = "net/minecraft/client/renderer/chunk/RenderChunk";
    private static final String POS = "net/minecraft/util/BlockPos";
    private static final String FACE = "Lnet/minecraft/util/EnumFacing;";
    private static final String OFFSET = "(L" + POS + ";L" + CHUNK + ";" + FACE + "ZI)L" + CHUNK + ";";
    private static final String FAST = "atw$unvisitedOffset";

    @Test void validatesTheActualSetterAndReadsPrivateMarkerInsideRenderChunk() throws IOException {
        ClassNode chunk = chunk();
        assertTrue(FastTerrainHook.installVisitCheck(chunk));
        assertFalse(FastTerrainHook.installVisitCheck(chunk));
        assertTrue(chunk.interfaces.contains("com/atw/optimalzone/hook/FastTerrainChunk"));
        MethodNode read = method(chunk, "atw$visited");
        assertEquals("(I)Z", read.desc);
        FieldInsnNode field = assertInstanceOf(FieldInsnNode.class, read.instructions.get(1));
        assertEquals(GETFIELD, field.getOpcode());
        assertEquals("frameIndex", field.name);
        for (AbstractInsnNode n : read.instructions) assertNotEquals(PUTFIELD, n.getOpcode());
    }

    @Test void missingStaticOrDifferentMarkerAndSetterCallbacksDisableAccess() throws IOException {
        for (int variant = 0; variant < 5; variant++) {
            ClassNode chunk = chunk();
            FieldNode marker = chunk.fields.stream().filter(f -> f.name.equals("frameIndex")).findFirst().orElseThrow();
            MethodNode set = method(chunk, "setFrameIndex");
            switch (variant) {
                case 0 -> chunk.fields.remove(marker);
                case 1 -> marker.access |= ACC_STATIC;
                case 2 -> marker.desc = "J";
                case 3 -> set.instructions.insert(callback());
                case 4 -> {
                    for (AbstractInsnNode n : set.instructions)
                        if (n instanceof FieldInsnNode f && f.getOpcode() == GETFIELD) f.name = "other";
                }
            }
            int interfaces = chunk.interfaces.size(), methods = chunk.methods.size();
            assertFalse(FastTerrainHook.installVisitCheck(chunk));
            assertEquals(interfaces, chunk.interfaces.size());
            assertEquals(methods, chunk.methods.size());
        }
    }

    @Test void onlySpecializesTheCapturedLoopOnceAndKeepsTheOriginalRangeChecks() {
        ClassNode c = terrain();
        MethodNode original = method(c, "getRenderChunkOffset");
        int size = original.instructions.size();
        assertTrue(FastTerrainHook.install(c));
        assertFalse(FastTerrainHook.install(c));
        assertEquals(3, c.methods.size());
        assertEquals(size, original.instructions.size());
        MethodInsnNode call = firstCall(method(c, "setupTerrain"));
        assertEquals(FAST, call.name);
        assertEquals(5, ((VarInsnNode)call.getPrevious()).var);
        MethodNode fast = method(c, FAST);
        assertEquals(fast.desc, call.desc);
        assertEquals(OFFSET.replace("ZI)", "ZII)"), fast.desc);
        StringBuilder sequence = new StringBuilder();
        for (AbstractInsnNode n : fast.instructions) {
            if (n instanceof MethodInsnNode m) sequence.append(m.name).append(' ');
            if (n instanceof FieldInsnNode field) assertNotEquals("frameIndex", field.name);
        }
        assertEquals("getRenderChunkNeighbour atw$visited getPosition getY ", sequence.toString());
    }

    @Test void rejectsMismatchedLoopExitsFrameLocalsAndInjectedCallbacksWithoutEditing() {
        for (int variant = 0; variant < 7; variant++) {
            ClassNode c = terrain();
            MethodNode setup = method(c, "setupTerrain");
            MethodNode offset = method(c, "getRenderChunkOffset");
            MethodInsnNode call = firstCall(setup);
            switch (variant) {
                case 0 -> ((JumpInsnNode)setup.instructions.get(13)).label = new LabelNode();
                case 1 -> ((VarInsnNode)setup.instructions.get(11)).var = 6;
                case 2 -> setup.instructions.insert(call, callback());
                case 3 -> offset.instructions.insert(firstCall(offset).getNext(), callback());
                case 4 -> ((VarInsnNode)firstCall(offset).getNext()).var = 7;
                case 5 -> ((MethodInsnNode)setup.instructions.get(12)).setOpcode(INVOKESTATIC);
                case 6 -> ((VarInsnNode)offset.instructions.getLast().getPrevious()).var = 2;
            }
            int size = setup.instructions.size();
            assertFalse(FastTerrainHook.install(c));
            assertEquals(size, setup.instructions.size());
            assertEquals(2, c.methods.size());
            assertEquals("getRenderChunkOffset", call.name);
        }
    }

    private static ClassNode chunk() throws IOException {
        ClassNode c = new ClassNode();
        try (var stream = RenderChunk.class.getResourceAsStream("RenderChunk.class")) {
            new ClassReader(stream).accept(c, 0);
        }
        return c;
    }

    private static MethodNode method(ClassNode c, String name) {
        return c.methods.stream().filter(m -> m.name.equals(name)).findFirst().orElseThrow();
    }

    private static MethodInsnNode firstCall(MethodNode m) {
        for (AbstractInsnNode n : m.instructions) if (n instanceof MethodInsnNode call) return call;
        throw new AssertionError();
    }

    private static MethodInsnNode callback() {
        return new MethodInsnNode(INVOKESTATIC, "Other", "callback", "()V", false);
    }

    // OptiFine adds this overload. Recreate just its neighbor lookup and height limit,
    // using the captured local slots and loop branch targets.
    private static ClassNode terrain() {
        ClassNode c = new ClassNode();
        c.name = GLOBAL;
        MethodNode setup = new MethodNode(ACC_PUBLIC, "setupTerrain",
                "(Lnet/minecraft/entity/Entity;DLnet/minecraft/client/renderer/culling/ICamera;IZ)V", null, null);
        c.methods.add(setup);
        InsnList loop = setup.instructions;
        LabelNode skip = new LabelNode();
        for (int slot : new int[]{0, 19, 30, 36}) loop.add(new VarInsnNode(ALOAD, slot));
        loop.add(new VarInsnNode(ILOAD, 28));
        loop.add(new VarInsnNode(ILOAD, 24));
        loop.add(new MethodInsnNode(INVOKESPECIAL, GLOBAL, "getRenderChunkOffset", OFFSET, false));
        loop.add(new VarInsnNode(ASTORE, 37));
        loop.add(new VarInsnNode(ALOAD, 37));
        loop.add(new JumpInsnNode(IFNULL, skip));
        loop.add(new VarInsnNode(ALOAD, 37));
        loop.add(new VarInsnNode(ILOAD, 5));
        loop.add(new MethodInsnNode(INVOKEVIRTUAL, CHUNK, "setFrameIndex", "(I)Z", false));
        loop.add(new JumpInsnNode(IFEQ, skip));
        loop.add(new InsnNode(NOP));
        loop.add(skip);
        loop.add(new InsnNode(RETURN));

        MethodNode offset = new MethodNode(ACC_PUBLIC, "getRenderChunkOffset", OFFSET, null, null);
        c.methods.add(offset);
        InsnList body = offset.instructions;
        LabelNode present = new LabelNode(), inside = new LabelNode();
        body.add(new VarInsnNode(ALOAD, 2));
        body.add(new VarInsnNode(ALOAD, 3));
        body.add(new MethodInsnNode(INVOKEVIRTUAL, CHUNK, "getRenderChunkNeighbour", "(" + FACE + ")L" + CHUNK + ";", false));
        body.add(new VarInsnNode(ASTORE, 6));
        body.add(new VarInsnNode(ALOAD, 6));
        body.add(new JumpInsnNode(IFNONNULL, present));
        body.add(new InsnNode(ACONST_NULL));
        body.add(new InsnNode(ARETURN));
        body.add(present);
        body.add(new VarInsnNode(ALOAD, 6));
        body.add(new MethodInsnNode(INVOKEVIRTUAL, CHUNK, "getPosition", "()L" + POS + ";", false));
        body.add(new MethodInsnNode(INVOKEVIRTUAL, POS, "getY", "()I", false));
        body.add(new VarInsnNode(ILOAD, 5));
        body.add(new JumpInsnNode(IF_ICMPLE, inside));
        body.add(new InsnNode(ACONST_NULL));
        body.add(new InsnNode(ARETURN));
        body.add(inside);
        body.add(new VarInsnNode(ALOAD, 6));
        body.add(new InsnNode(ARETURN));
        return c;
    }
}
