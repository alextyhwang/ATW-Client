package com.atw.renderboost.hook;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

class ShaderPackHookTest {
    private static String fit(String source) { return PackWords.apple(source).toString(); }

    @Test void whatAppleRefusesIsChanged() {
        assertEquals("/* a */\n#version 120\n#extension GL_EXT_gpu_shader4 : enable\nint a = b % 3;\n", fit("/* a */\n#version 130\nint a = b % 3;\n"));
        assertEquals("#version 120\n#extension GL_EXT_gpu_shader4 : enable\nflat varying vec4 color;\n", fit("#version 120 \nflat varying vec4 color;\n"));
        assertEquals("void a();\n\nvoid b();\n", fit("void a();\n#extension GL_ARB_shader_image_load_store : enable\nvoid b();\n"));
        assertEquals("uniform int blockEntityId;\n", fit("attribute int blockEntityId;\n"));
    }

    @Test void everythingElseStays() {
        for (String same : new String[]{"#version 120\nvarying vec4 color; // flat\n", "#version 400 compatibility\nin vec2 a;\n", "attribute vec4 mc_Entity;\nuniform int blockEntityId;\n"})
            assertEquals(same, fit(same));
    }

    @Test void otherDriversGetTheOneWordAskedFor() {
        assertEquals("#version 120\n#extension GL_EXT_gpu_shader4 : enable\nflat varying vec4 a;\n", PackWords.asked("#version 120\nflat varying vec4 a;\n").toString());
        for (String same : new String[]{"#version 130\nflat varying vec4 a;\n", "#version 120\nattribute int blockEntityId;\n"}) assertEquals(same, PackWords.asked(same).toString());
    }

    @Test void everySourceGoesThroughIt() {
        ClassNode node = new ClassNode();
        MethodNode method = new MethodNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC, "createVertShader", "()I", null, null);
        for (int i = 0; i < 3; i++) method.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, ShaderPackHook.GL, "glShaderSourceARB", "(ILjava/lang/CharSequence;)V", false));
        node.methods.add(method);
        assertEquals(3, ShaderPackHook.patch(node));
        assertEquals("fit", ((MethodInsnNode) method.instructions.getFirst()).name);
        assertEquals(6, method.instructions.size());
        assertEquals(0, ShaderPackHook.patch(new ClassNode()));
        assertFalse(ShaderPackHook.fresh(node));
        MethodNode setup = new MethodNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC, "setupFrameBuffer", "()V", null, null);
        setup.instructions.add(new InsnNode(Opcodes.RETURN));
        node.methods.add(setup);
        assertTrue(ShaderPackHook.fresh(node));
        assertEquals("clear", ((MethodInsnNode) setup.instructions.getFirst()).name);
    }
}
