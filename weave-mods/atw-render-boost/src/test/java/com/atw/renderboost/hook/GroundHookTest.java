package com.atw.renderboost.hook;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

class GroundHookTest implements Opcodes {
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
        for (String name : new String[]{GroundHook.BUFFER, GroundHook.PIECE, GroundHook.LIST}) {
            ClassNode node = type(name, "other I");
            assertFalse(GroundHook.change(node), name);
            assertTrue(node.interfaces.isEmpty() && node.methods.isEmpty(), name);
        }
    }

    @Test void methodsWeaveHasRenamedAreFound() {
        assertTrue(HookSupport.named("updateChunks", "updateChunks"));
        assertTrue(HookSupport.named("$weave_potentialConflict$updateChunks", "updateChunks"));
        assertFalse(HookSupport.named("handler$zdf000$updateChunks", "updateChunks"));
        assertFalse(HookSupport.named("other", "updateChunks"));
    }

    @Test void theBufferTellsWhereItsPartLies() {
        ClassNode node = type(GroundHook.BUFFER, "vboRegion Lnet/optifine/render/VboRegion;", "vboRange Lnet/optifine/render/VboRange;", "drawMode I");
        assertTrue(GroundHook.change(node));
        assertEquals(5, node.methods.size());
        assertTrue(node.interfaces.contains("com/atw/renderboost/ground/GroundPart"));
    }

    @Test void theListAsksUsFirst() {
        ClassNode node = type(GroundHook.LIST, "viewEntityX D", "viewEntityY D", "viewEntityZ D");
        MethodNode layer = method("renderChunkLayer", "(Lnet/minecraft/util/EnumWorldBlockLayer;)V", new InsnNode(NOP), new InsnNode(RETURN));
        node.methods.add(layer);
        node.methods.add(method("setupArrayPointers", "()V", new InsnNode(RETURN)));
        assertTrue(GroundHook.change(node));
        assertEquals("ready", ((MethodInsnNode) layer.instructions.getFirst()).name);
        // OptiFine's own way is still there, behind ours.
        assertEquals(RETURN, layer.instructions.getLast().getOpcode());
        assertTrue(layer.instructions.size() > 8);
    }
}
