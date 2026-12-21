package com.atw.renderboost.hook;

import java.io.InputStream;
import java.util.zip.ZipFile;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.BasicVerifier;

import static org.junit.jupiter.api.Assertions.*;
import static org.objectweb.asm.Opcodes.*;

class ParticleHookTest {
    private static ClassNode read(String name) throws Exception {
        ClassNode node = new ClassNode();
        try (ZipFile jar = new ZipFile(System.getProperty("atwboost.namePrepMappedJar"));
             InputStream in = jar.getInputStream(jar.getEntry("net/minecraft/client/" + name + ".class"))) {
            new ClassReader(in).accept(node, 0);
        }
        return node;
    }

    @Test void verifiesTheFourVerticesAndLeavesAllFallbackCalls() throws Exception {
        ClassNode node = read("particle/EntityFX");
        assertTrue(ParticleHook.patchBillboard(node));
        assertFalse(ParticleHook.patchBillboard(node));
        MethodNode render = node.methods.stream().filter(m -> "renderParticle".equals(m.name)).findFirst().get();
        new Analyzer<>(new BasicVerifier()).analyze(node.name, render);
        int emitted = 0, original = 0, brightness = 0;
        for (AbstractInsnNode insn : render.instructions.toArray()) {
            if (!(insn instanceof MethodInsnNode)) continue;
            String name = ((MethodInsnNode)insn).name;
            if ("emit".equals(name)) emitted++;
            if ("endVertex".equals(name)) original++;
            if ("getBrightnessForRender".equals(name)) brightness++;
        }
        assertEquals(4, emitted);
        assertEquals(4, original);
        assertEquals(1, brightness);
    }

    @Test void unknownVertexSideEffectsLeaveOriginalMethodIntact() throws Exception {
        ClassNode node = read("particle/EntityFX");
        MethodNode render = node.methods.stream().filter(m -> "renderParticle".equals(m.name)).findFirst().get();
        for (AbstractInsnNode insn : render.instructions.toArray()) {
            if (insn instanceof MethodInsnNode && "tex".equals(((MethodInsnNode)insn).name)) {
                render.instructions.insert(insn, new MethodInsnNode(INVOKESTATIC, "other/Mod", "callback", "()V", false));
                break;
            }
        }
        int size = render.instructions.size();
        assertFalse(ParticleHook.patchBillboard(node));
        assertEquals(size, render.instructions.size());
    }

    @Test void rendererStateGuardRequiresAllFieldsAndRejectsShaderCallsWithoutTheirPredicate() throws Exception {
        ClassNode node = read("renderer/WorldRenderer");
        assertTrue(ParticleHook.addGuard(node));
        assertFalse(ParticleHook.addGuard(node));
        new Analyzer<>(new BasicVerifier()).analyze(node.name, node.methods.get(node.methods.size() - 1));
        node = read("renderer/WorldRenderer");
        node.fields.removeIf(f -> "xOffset".equals(f.name));
        assertFalse(ParticleHook.addGuard(node));
        node = read("renderer/WorldRenderer");
        node.methods.get(0).instructions.insert(new MethodInsnNode(INVOKESTATIC, "optifine/SVertexBuilder", "hook", "()V", false));
        assertFalse(ParticleHook.addGuard(node));
    }
}
