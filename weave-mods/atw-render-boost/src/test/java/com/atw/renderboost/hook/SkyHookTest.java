package com.atw.renderboost.hook;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

class SkyHookTest implements Opcodes {
    private static final String LAYER = "(Lnet/minecraft/util/EnumWorldBlockLayer;DILnet/minecraft/entity/Entity;)I";

    private static MethodNode method(ClassNode in, String name, String desc, AbstractInsnNode... body) {
        MethodNode method = new MethodNode(ACC_PRIVATE, name, desc, null, null);
        for (AbstractInsnNode insn : body) method.instructions.add(insn);
        in.methods.add(method);
        return method;
    }
    private static MethodInsnNode call(String owner, String name, String desc) { return new MethodInsnNode(INVOKEVIRTUAL, owner, name, desc, false); }
    private static MethodInsnNode layer() { return call(SkyHook.WORLD, "renderBlockLayer", LAYER); }
    private static MethodInsnNode shade() { return new MethodInsnNode(INVOKESTATIC, SkyHook.STATE, "shadeModel", "(I)V", false); }
    private static MethodInsnNode lens() { return new MethodInsnNode(INVOKESTATIC, "org/lwjgl/util/glu/Project", "gluPerspective", "(FFFF)V", false); }
    private static MethodInsnNode sky() { return call(SkyHook.WORLD, "renderSky", "(FI)V"); }
    private static AbstractInsnNode flat() { return new IntInsnNode(SIPUSH, 7424); }

    private static List<String> names(MethodNode method) {
        List<String> names = new ArrayList<>();
        for (AbstractInsnNode insn : method.instructions) if (insn instanceof MethodInsnNode) names.add(((MethodInsnNode) insn).name); else if (insn instanceof IntInsnNode) names.add("" + ((IntInsnNode) insn).operand);
        return names;
    }
    private static ClassNode view(String fog) { ClassNode node = new ClassNode(); node.name = SkyHook.VIEW; if (fog != null) method(node, fog, "(IF)V", new InsnNode(RETURN)); return node; }

    @Test void theSkyComesAfterTheThreeSolidLayersAndBeforeWater() {
        ClassNode node = view("setupFog");
        MethodNode world = method(node, "$weave_potentialConflict$renderWorldPass", "(IFJ)V", lens(), sky(), lens(), new IntInsnNode(SIPUSH, 7425), shade(), layer(), layer(), layer(), flat(), shade(), layer(), new InsnNode(RETURN));
        assertTrue(SkyHook.sky(node));
        assertEquals("[perspective, sky, gluPerspective, 7425, shadeModel, renderBlockLayer, renderBlockLayer, renderBlockLayer, draw, 7424, shadeModel, renderBlockLayer]", names(world).toString());
        assertTrue(node.interfaces.contains("com/atw/renderboost/sky/SkyPlace"));
        assertEquals("[setupFog]", names(node.methods.get(node.methods.size() - 1)).toString());
    }

    /** One of them missing or twice: nothing is changed, or the sky would be missing or drawn twice. */
    @Test void anotherOrderStaysAsItIs() {
        AbstractInsnNode[][] others = {
                {lens(), layer(), layer(), layer(), flat(), shade(), layer()},
                {lens(), sky(), sky(), layer(), layer(), layer(), flat(), shade(), layer()},
                {lens(), layer(), sky(), layer(), layer(), flat(), shade(), layer()},
                {lens(), sky(), layer(), layer(), flat(), shade(), layer()},
                {lens(), sky(), layer(), layer(), layer(), layer()},
                {sky(), layer(), layer(), layer(), flat(), shade(), layer()}};
        for (AbstractInsnNode[] body : others) {
            ClassNode node = view("setupFog");
            MethodNode world = method(node, "renderWorldPass", "(IFJ)V", body);
            String before = names(world).toString();
            assertFalse(SkyHook.sky(node), before);
            assertEquals(before, names(world).toString());
            assertTrue(node.interfaces.isEmpty());
        }
        ClassNode without = view(null);
        method(without, "renderWorldPass", "(IFJ)V", lens(), sky(), layer(), layer(), layer(), flat(), shade(), layer());
        assertFalse(SkyHook.sky(without));
    }

    @Test void anEmptyPictureIsAskedFor() {
        ClassNode node = new ClassNode();
        node.name = SkyHook.WORLD;
        assertFalse(SkyHook.outlines(node));
        MethodNode copy = method(node, "renderEntityOutlineFramebuffer", "()V", call(SkyHook.WORLD, "isRenderEntityOutlines", "()Z"), new InsnNode(POP), new InsnNode(RETURN));
        assertTrue(SkyHook.outlines(node));
        assertEquals("[empty, isRenderEntityOutlines]", names(copy).toString());
    }
}
