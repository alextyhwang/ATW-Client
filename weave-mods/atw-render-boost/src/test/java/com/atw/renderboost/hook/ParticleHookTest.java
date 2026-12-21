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
        return readMapped("client/" + name);
    }

    private static ClassNode readMapped(String name) throws Exception {
        ClassNode node = new ClassNode();
        try (ZipFile jar = new ZipFile(System.getProperty("atwboost.namePrepMappedJar"));
             InputStream in = jar.getInputStream(jar.getEntry("net/minecraft/" + name + ".class"))) {
            new ClassReader(in).accept(node, 0);
        }
        return node;
    }

    @Test void scopesLightReuseToOneParticlePassIncludingExceptionalExit() throws Exception {
        for (String name : new String[]{"entity/Entity", "client/particle/EffectRenderer"}) {
            ClassNode node = readMapped(name);
            assertTrue(ParticleLightHook.patch(node));
            assertFalse(ParticleLightHook.patch(node));
            boolean entity = name.startsWith("entity/");
            String target = entity ? "getBrightnessForRender" : "renderParticles";
            MethodNode method = node.methods.stream().filter(m -> target.equals(m.name)).findFirst().get();
            new Analyzer<>(new BasicVerifier()).analyze(node.name, method);
            if (!entity) assertNull(method.tryCatchBlocks.get(method.tryCatchBlocks.size()-1).type);
        }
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

    @Test void widePathKeepsOneLightingReadAndFourVertexCompletions() throws Exception {
        ClassNode node = read("particle/EntityFX");
        assertTrue(ParticleHook.patchBillboard(node, true));
        MethodNode render = node.methods.stream().filter(m -> "renderParticle".equals(m.name)).findFirst().get();
        new Analyzer<>(new BasicVerifier()).analyze(node.name, render);
        int wide = 0, packed = 0, brightness = 0, fallback = 0;
        for (AbstractInsnNode i : render.instructions) {
            if (!(i instanceof MethodInsnNode)) continue;
            String name = ((MethodInsnNode)i).name;
            if ("emitWide".equals(name)) wide++;
            if ("colorLight".equals(name)) packed++;
            if ("getBrightnessForRender".equals(name)) brightness++;
            if ("endVertex".equals(name)) fallback++;
        }
        assertEquals(4, wide);
        assertEquals(1, packed);
        assertEquals(1, brightness);
        assertEquals(4, fallback);
    }

    @Test void quadWriterRetainsThePackedAndOriginalBranchesAfterOneBrightnessRead() throws Exception {
        ClassNode node = read("particle/EntityFX");
        assertTrue(ParticleHook.patchBillboard(node, false, true));
        assertFalse(ParticleHook.patchBillboard(node, false, true));
        MethodNode render = method(node, "renderParticle");
        new Analyzer<>(new BasicVerifier()).analyze(node.name, render);
        assertEquals(1, calls(render, "getBrightnessForRender"));
        assertEquals(1, calls(render, "canCommitQuad"));
        assertEquals(1, calls(render, "colorLight"));
        assertEquals(1, calls(render, "emitQuad"));
        assertEquals(4, calls(render, "emit"));
        assertEquals(4, calls(render, "endVertex"));
    }

    @Test void onlyKnownCompletionAndGrowthChecksCanBeCombined() throws Exception {
        ClassNode renderer = optifineBuilder();
        assertTrue(ParticleHook.addGuard(renderer, true));
        MethodNode commit = method(renderer, "atwboost$commitQuad");
        assertEquals(1, calls(commit, "endVertex"));
        assertEquals(ICONST_3, commit.instructions.get(3).getOpcode());
        for (MethodNode m : renderer.methods) if (m.name.startsWith("atwboost$"))
            new Analyzer<>(new BasicVerifier()).analyze(renderer.name, m);

        for (String name : new String[]{"endVertex", "growBuffer"}) {
            ClassNode changed = optifineBuilder();
            method(changed, name).instructions.insert(
                    new MethodInsnNode(INVOKESTATIC, "other/Mod", "callback", "()V", false));
            assertTrue(ParticleHook.addGuard(changed, true));
            assertFalse(changed.methods.stream().anyMatch(m -> "atwboost$commitQuad".equals(m.name)));
            assertEquals(1, calls(method(changed, name), "callback"));
        }
        renderer = optifineBuilder();
        assertTrue(ParticleHook.addGuard(renderer, false));
        assertFalse(renderer.methods.stream().anyMatch(m -> "atwboost$commitQuad".equals(m.name)));
    }

    private static MethodNode method(ClassNode owner, String name) {
        return owner.methods.stream().filter(m -> name.equals(m.name)).findFirst().get();
    }

    private static int calls(MethodNode method, String name) {
        int count = 0;
        for (AbstractInsnNode n : method.instructions)
            if (n instanceof MethodInsnNode && name.equals(((MethodInsnNode)n).name)) ++count;
        return count;
    }

    // Build the known OptiFine capacity branch and index reset on the public MCP fixture.
    private static ClassNode optifineBuilder() throws Exception {
        ClassNode node = read("renderer/WorldRenderer");
        String format = "net/minecraft/client/renderer/vertex/VertexFormat";
        String element = "Lnet/minecraft/client/renderer/vertex/VertexFormatElement;";
        MethodNode grow = method(node, "growBuffer");
        for (AbstractInsnNode n : grow.instructions) {
            if (n.getOpcode() == IF_ICMPGT) {
                LabelNode enough = new LabelNode();
                grow.instructions.insertBefore(n, new JumpInsnNode(IF_ICMPLE, enough));
                grow.instructions.set(n, new JumpInsnNode(GOTO, ((JumpInsnNode)n).label));
                grow.instructions.add(enough);
                grow.instructions.add(new InsnNode(RETURN));
                break;
            }
        }
        InsnList reset = new InsnList();
        reset.add(new VarInsnNode(ALOAD, 0));
        reset.add(new InsnNode(ICONST_0));
        reset.add(new FieldInsnNode(PUTFIELD, node.name, "vertexFormatIndex", "I"));
        reset.add(new VarInsnNode(ALOAD, 0));
        reset.add(new VarInsnNode(ALOAD, 0));
        reset.add(new FieldInsnNode(GETFIELD, node.name, "vertexFormat", "L" + format + ";"));
        reset.add(new VarInsnNode(ALOAD, 0));
        reset.add(new FieldInsnNode(GETFIELD, node.name, "vertexFormatIndex", "I"));
        reset.add(new MethodInsnNode(INVOKEVIRTUAL, format, "getElement", "(I)" + element, false));
        reset.add(new FieldInsnNode(PUTFIELD, node.name, "vertexFormatElement", element));
        reset.add(new MethodInsnNode(INVOKESTATIC, "net/optifine/Config", "isShaders", "()Z", false));
        LabelNode done = new LabelNode();
        reset.add(new JumpInsnNode(IFEQ, done));
        reset.add(new MethodInsnNode(INVOKESTATIC, "other/Mod", "shaderCallback", "()V", false));
        reset.add(done);
        InsnList end = method(node, "endVertex").instructions;
        for (AbstractInsnNode n : end) if (n.getOpcode() == RETURN) {
            end.insertBefore(n, reset);
            break;
        }
        return node;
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
