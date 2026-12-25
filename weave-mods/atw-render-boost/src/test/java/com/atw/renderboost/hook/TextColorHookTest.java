package com.atw.renderboost.hook;

import static org.junit.jupiter.api.Assertions.*;

import com.atw.renderboost.TextColor;
import java.nio.FloatBuffer;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

class TextColorHookTest implements Opcodes {
    private static final String BUFFER = "Ljava/nio/FloatBuffer;";

    /** A font with as many questions for the color as asked for, which hands back what it read. */
    private static ClassNode font(int questions, int what) {
        ClassNode node = new ClassNode();
        node.visit(V1_8, ACC_PUBLIC, "Font", null, "java/lang/Object", null);
        for (String part : new String[]{"red", "blue", "green", "alpha"}) node.visitField(ACC_PUBLIC, part, "F", null, null);
        node.visitField(ACC_PUBLIC | ACC_STATIC, "currentColor", BUFFER, null, null);
        MethodVisitor make = node.visitMethod(ACC_PUBLIC, "<init>", "()V", null, null);
        make.visitVarInsn(ALOAD, 0);
        make.visitMethodInsn(INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        make.visitInsn(RETURN);
        make.visitMaxs(1, 1);
        MethodVisitor text = node.visitMethod(ACC_PUBLIC, "renderStringAtPos", "(Ljava/lang/String;ZI)V", null, null);
        for (int i = 0; i < questions; i++) {
            text.visitIntInsn(SIPUSH, what);
            text.visitFieldInsn(GETSTATIC, "Font", "currentColor", BUFFER);
            text.visitMethodInsn(INVOKESTATIC, "org/lwjgl/opengl/GL11", "glGetFloat", "(I" + BUFFER + ")V", false);
        }
        text.visitInsn(RETURN);
        text.visitMaxs(2, 4);
        return node;
    }

    @Test void theFontsOwnColorTakesThePlaceOfTheQuestion() throws Exception {
        ClassNode node = font(1, 2816);
        assertTrue(TextColorHook.change(node));
        ClassWriter out = new ClassWriter(0);
        node.accept(out);
        byte[] bytes = out.toByteArray();
        Class<?> type = new ClassLoader(getClass().getClassLoader()) { Class<?> define() { return defineClass("Font", bytes, 0, bytes.length); } }.define();
        Object font = type.getConstructor().newInstance();
        FloatBuffer to = FloatBuffer.allocate(16);
        type.getField("currentColor").set(null, to);
        // The font's names for green and blue are the wrong way round. What counts is the order in which it sets them.
        type.getField("red").setFloat(font, 0.1f);
        type.getField("blue").setFloat(font, 0.2f);
        type.getField("green").setFloat(font, 0.3f);
        type.getField("alpha").setFloat(font, 0.4f);
        TextColor.known = true;
        type.getMethod("renderStringAtPos", String.class, boolean.class, int.class).invoke(font, "a", false, -1);
        assertArrayEquals(new float[]{0.1f, 0.2f, 0.3f, 0.4f}, new float[]{to.get(0), to.get(1), to.get(2), to.get(3)});
        assertEquals(0, to.position(), "Lunar reads it from its beginning");
    }

    /** As Weave shows it to a hook. The finished classes in ATW_BAKED no longer have this name. */
    @Test void lunarsMethodIsFoundUnderWeavesNameForIt() {
        ClassNode node = font(1, 2816);
        node.methods.get(1).name = NameParseHookStage.PREFIX + "renderStringAtPos";
        assertTrue(TextColorHook.change(node));
    }

    @Test void anotherFontStaysAsItIs() {
        for (ClassNode other : new ClassNode[]{font(0, 2816), font(2, 2816), font(1, 2982)}) {
            int before = other.methods.get(1).instructions.size();
            assertFalse(TextColorHook.change(other));
            assertEquals(before, other.methods.get(1).instructions.size());
        }
        ClassNode without = font(1, 2816);
        without.fields.remove(1);
        assertFalse(TextColorHook.change(without));
    }
}
