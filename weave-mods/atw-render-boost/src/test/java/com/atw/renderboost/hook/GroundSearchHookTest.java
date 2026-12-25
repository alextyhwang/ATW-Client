package com.atw.renderboost.hook;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

class GroundSearchHookTest implements Opcodes {
    private static ClassNode type(String name, String... fields) {
        ClassNode node = new ClassNode();
        node.version = V1_8;
        node.name = name;
        node.superName = "java/lang/Object";
        for (String field : fields) node.fields.add(new FieldNode(ACC_PUBLIC, field.split(" ")[0], field.split(" ")[1], null, null));
        return node;
    }

    private static MethodNode method(String name, String desc, AbstractInsnNode... body) {
        MethodNode method = new MethodNode(ACC_PUBLIC, name, desc, null, null);
        for (AbstractInsnNode insn : body) method.instructions.add(insn);
        return method;
    }

    @Test void anotherOptiFineStaysAsItIs() {
        for (String name : new String[]{GroundSearchHook.PIECE, GroundSearchHook.WORLD, GroundSearchHook.CAMERA, GroundSearchHook.PLANES}) {
            ClassNode node = type(name, "other I");
            assertFalse(GroundSearchHook.change(node), name);
            assertTrue(node.interfaces.isEmpty() && node.methods.isEmpty(), name);
        }
    }

    /** Without the places where its openings change, the search would miss ground: nothing of the class may be touched then. */
    @Test void aPieceThatCannotTellStaysAsItIs() {
        ClassNode node = type(GroundSearchHook.PIECE, "renderInfo Lnet/minecraft/client/renderer/RenderGlobal$ContainerLocalRenderInformation;");
        assertFalse(GroundSearchHook.change(node));
        assertTrue(node.interfaces.isEmpty() && node.methods.isEmpty());
    }

    @Test void aWorldWithoutTheKnownPlaceStaysAsItIs() {
        String list = "Ljava/util/List;";
        ClassNode node = type(GroundSearchHook.WORLD, "viewFrustum Lnet/minecraft/client/renderer/ViewFrustum;", "renderDistanceChunks I", "renderDistanceSq I", "renderInfos " + list, "renderInfosEntities " + list, "renderInfosTileEntities " + list);
        MethodNode setup = method("setupTerrain", "(Lnet/minecraft/entity/Entity;DLnet/minecraft/client/renderer/culling/ICamera;IZ)V", new InsnNode(RETURN));
        node.methods.add(setup);
        node.methods.add(method("clearRenderInfos", "()V", new InsnNode(RETURN)));
        assertFalse(GroundSearchHook.change(node));
        assertEquals(1, setup.instructions.size());
        assertTrue(node.interfaces.isEmpty());
    }
}
