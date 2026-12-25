package com.atw.renderboost.hook;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

class StillHookTest implements Opcodes {
    private static final String MODELS = "net/minecraft/client/renderer/BlockModelRenderer", DESC = "(Lnet/minecraft/client/resources/model/IBakedModel;FFFF)V";

    private static ClassNode frame(int calls) {
        ClassNode node = new ClassNode();
        node.name = StillHook.FRAME;
        MethodNode draw = new MethodNode(ACC_PUBLIC, "doRender", "()V", null, null);
        for (int i = 0; i < calls; i++) draw.instructions.add(new MethodInsnNode(INVOKEVIRTUAL, MODELS, "renderModelBrightnessColor", DESC, false));
        draw.instructions.add(new InsnNode(RETURN));
        node.methods.add(draw);
        return node;
    }

    @Test void theWoodComesFromUs() {
        ClassNode node = frame(1);
        assertTrue(StillHook.change(node));
        MethodInsnNode call = (MethodInsnNode) node.methods.get(0).instructions.getFirst();
        assertEquals(INVOKESTATIC, call.getOpcode());
        assertEquals("com/atw/renderboost/ground/FrameWood", call.owner);
        assertEquals("(L" + MODELS + ";" + DESC.substring(1), call.desc);
    }

    @Test void anotherRendererStaysAsItIs() {
        for (int calls : new int[]{0, 2}) {
            ClassNode node = frame(calls);
            assertFalse(StillHook.change(node));
            for (AbstractInsnNode insn : node.methods.get(0).instructions) assertNotEquals(INVOKESTATIC, insn.getOpcode());
        }
    }

    private static ClassNode world(String... sections) {
        ClassNode node = new ClassNode();
        node.name = StillHook.WORLD;
        MethodNode draw = new MethodNode(ACC_PUBLIC, "renderEntities", "()V", null, null);
        for (String section : sections) {
            draw.instructions.add(new LdcInsnNode(section));
            // Where Lunar is told about the entities.
            if (section.equals("entities")) draw.instructions.add(new MethodInsnNode(INVOKESPECIAL, StillHook.WORLD, "handler$lunar$onEntityRendering", "()V", false));
            draw.instructions.add(new MethodInsnNode(INVOKEVIRTUAL, "net/minecraft/profiler/Profiler", "endStartSection", "(Ljava/lang/String;)V", false));
        }
        draw.instructions.add(new InsnNode(RETURN));
        node.methods.add(draw);
        return node;
    }

    @Test void shadowsAreGatheredBetweenTheTwoSections() {
        ClassNode node = world("global", "entities", "blockentities");
        assertTrue(StillHook.change(node));
        StringBuilder calls = new StringBuilder();
        for (AbstractInsnNode insn : node.methods.get(0).instructions)
            calls.append(insn instanceof LdcInsnNode ? ((LdcInsnNode) insn).cst + " " : insn instanceof MethodInsnNode && insn.getOpcode() == INVOKESTATIC ? ((MethodInsnNode) insn).name + " " : "");
        assertEquals("global entities open blockentities close ", calls.toString());
    }

    @Test void otherSectionsStayAsTheyAre() {
        for (String[] sections : new String[][]{{"global", "entities"}, {"blockentities", "entities"}, {"entities", "entities", "blockentities"}}) {
            ClassNode node = world(sections);
            int size = node.methods.get(0).instructions.size();
            assertFalse(StillHook.change(node));
            assertEquals(size, node.methods.get(0).instructions.size());
        }
    }

    @Test void mapsStayWithMinecraftUntilBothAreHeard() {
        ClassNode all = new ClassNode(), one = new ClassNode();
        all.name = StillHook.ALL_MAPS;
        one.name = StillHook.MAP;
        assertFalse(StillHook.change(all));
        assertFalse(StillHook.change(one));
        assertFalse(StillHook.maps());
        MethodNode clear = new MethodNode(ACC_PUBLIC, "clearLoadedMaps", "()V", null, null);
        clear.instructions.add(new InsnNode(RETURN));
        all.methods.add(clear);
        assertTrue(StillHook.change(all));
        assertEquals("forget", ((MethodInsnNode) clear.instructions.getFirst()).name);
        assertFalse(StillHook.maps());
    }
}
