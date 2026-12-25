package com.atw.renderboost.hook;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

class TileHookTest implements Opcodes {
    private static final String TILE = "Lnet/minecraft/tileentity/TileEntity;";

    private static ClassNode node(String name, String method, String desc, AbstractInsnNode... body) {
        ClassNode node = new ClassNode();
        node.name = name;
        MethodNode draw = new MethodNode(ACC_PUBLIC, method, desc, null, null);
        for (AbstractInsnNode insn : body) draw.instructions.add(insn);
        node.methods.add(draw);
        return node;
    }

    private static MethodInsnNode call(String owner, String name, String desc) { return new MethodInsnNode(INVOKEVIRTUAL, owner, name, desc, false); }
    private static MethodInsnNode each() { return call(TileHook.TILES, "renderTileEntity", "(" + TILE + "FI)V"); }
    private static MethodInsnNode cracks() { return call(TileHook.WORLD, "preRenderDamagedBlocks", "()V"); }

    @Test void bothLoopsAskUsAndCracksComeAfter() {
        ClassNode node = node(TileHook.WORLD, "renderEntities", "()V", new InsnNode(ICONST_M1), each(), new InsnNode(ICONST_M1), each(), cracks(), new VarInsnNode(ILOAD, 1), each(), new InsnNode(RETURN));
        assertTrue(TileHook.change(node));
        StringBuilder names = new StringBuilder();
        for (AbstractInsnNode insn : node.methods.get(0).instructions) if (insn instanceof MethodInsnNode) names.append(((MethodInsnNode) insn).name).append(' ');
        // The third one draws cracks over a chest and stays Minecraft's.
        assertEquals("draw draw close preRenderDamagedBlocks renderTileEntity ", names.toString());
    }

    @Test void anotherWorldStaysAsItIs() {
        for (AbstractInsnNode[] body : new AbstractInsnNode[][]{{new InsnNode(ICONST_M1), each(), cracks()}, {new InsnNode(ICONST_M1), each(), new InsnNode(ICONST_M1), each()}}) {
            ClassNode node = node(TileHook.WORLD, "renderEntities", "()V", body);
            assertFalse(TileHook.change(node));
            for (AbstractInsnNode insn : node.methods.get(0).instructions) assertNotEquals(INVOKESTATIC, insn.getOpcode());
        }
    }

    @Test void onlyTheFirstDrawingIsOurs() {
        String desc = "(" + TILE + "DDDFI)V";
        ClassNode node = node(TileHook.TILES, "renderTileEntity", "(" + TILE + "FI)V", call(TileHook.TILES, "renderTileEntityAt", desc), call(TileHook.TILES, "renderTileEntityAt", desc));
        assertTrue(TileHook.change(node));
        assertEquals("at", ((MethodInsnNode) node.methods.get(0).instructions.getFirst()).name);
        assertEquals("renderTileEntityAt", ((MethodInsnNode) node.methods.get(0).instructions.getLast()).name);
        assertFalse(TileHook.change(node(TileHook.TILES, "renderTileEntity", "(" + TILE + "FI)V", new InsnNode(RETURN))));
    }
}
