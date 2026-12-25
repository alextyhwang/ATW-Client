package com.atw.renderboost.hook;

import net.weavemc.api.Hook;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.BasicVerifier;

import java.io.File;
import java.io.InputStream;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class ChunkBufferHookTest {
    private static final String WR = "net/minecraft/client/renderer/WorldRenderer";

    private static Hook.AssemblerConfig cfg() {
        return (Hook.AssemblerConfig) Proxy.newProxyInstance(ChunkBufferHookTest.class.getClassLoader(),
                new Class<?>[]{Hook.AssemblerConfig.class}, (proxy, method, args) -> null);
    }

    private static ClassNode builder(int... sizes) {
        ClassNode node = new ClassNode();
        node.name = "net/minecraft/client/renderer/RegionRenderCacheBuilder";
        node.superName = "java/lang/Object";
        MethodNode init = new MethodNode(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        init.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
        init.instructions.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false));
        for (int size : sizes) {
            init.instructions.add(new TypeInsnNode(Opcodes.NEW, WR));
            init.instructions.add(new InsnNode(Opcodes.DUP));
            init.instructions.add(new LdcInsnNode(size));
            init.instructions.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, WR, "<init>", "(I)V", false));
            init.instructions.add(new InsnNode(Opcodes.POP));
        }
        // An unrelated int constant must not change.
        init.instructions.add(new LdcInsnNode(2097152));
        init.instructions.add(new InsnNode(Opcodes.POP));
        init.instructions.add(new InsnNode(Opcodes.RETURN));
        init.maxLocals = 1; init.maxStack = 3;
        node.methods.add(init);
        return node;
    }

    private static List<Integer> ints(ClassNode node) {
        List<Integer> out = new ArrayList<>();
        for (AbstractInsnNode insn : node.methods.get(0).instructions)
            if (insn instanceof LdcInsnNode && ((LdcInsnNode) insn).cst instanceof Integer) out.add((Integer) ((LdcInsnNode) insn).cst);
        return out;
    }

    @Test void shrinksOnlyWorldRendererInitialSizesAndIsIdempotent() throws Exception {
        ClassNode node = builder(2097152, 131072, 131072, 262144);
        new ChunkBufferHook().transform(node, cfg());
        assertEquals(java.util.Arrays.asList(2097152, 131072, 131072, 262144), asked(node.methods.get(0)));
        new ChunkBufferHook().transform(node, cfg());
        assertEquals(java.util.Arrays.asList(2097152, 131072, 131072, 262144), asked(node.methods.get(0)), "second pass changes nothing");
        new Analyzer<>(new BasicVerifier()).analyze(node.name, node.methods.get(0));
    }

    /** The sizes that are given to ChunkBufferHook.size where the buffer is made. */
    private static List<Integer> asked(MethodNode method) {
        List<Integer> out = new ArrayList<>();
        for (AbstractInsnNode insn : method.instructions)
            if (insn instanceof MethodInsnNode && ((MethodInsnNode) insn).name.equals("size")) out.add((Integer) ((LdcInsnNode) insn.getPrevious()).cst);
        return out;
    }

    @Test void leanSizesAreSmallerAndNeverVanillaSizes() {
        for (int vanilla : new int[]{2097152, 262144, 131072}) {
            int lean = ChunkBufferHook.leanSize(vanilla);
            assertTrue(lean < vanilla);
            assertEquals(lean, ChunkBufferHook.leanSize(lean));
        }
        assertEquals(12345, ChunkBufferHook.leanSize(12345));
    }

    @Test void systemPropertyTurnsItOff() {
        String old = System.getProperty(ChunkBufferHook.PROPERTY);
        try {
            System.setProperty(ChunkBufferHook.PROPERTY, "false");
            ClassNode node = builder(2097152);
            new ChunkBufferHook().transform(node, cfg());
            assertEquals(java.util.Arrays.asList(2097152, 2097152), ints(node));
        } finally {
            if (old == null) System.clearProperty(ChunkBufferHook.PROPERTY); else System.setProperty(ChunkBufferHook.PROPERTY, old);
        }
    }

    @Test void matchesTheRealMinecraftBuilder() throws Exception {
        String jar = System.getProperty("atwboost.namePrepMappedJar", "");
        assumeTrue(!jar.isEmpty() && new File(jar).isFile(), "mapped client jar not present");
        ClassNode node = new ClassNode();
        try (ZipFile zip = new ZipFile(jar);
             InputStream in = zip.getInputStream(zip.getEntry("net/minecraft/client/renderer/RegionRenderCacheBuilder.class"))) {
            new ClassReader(in).accept(node, 0);
        }
        new ChunkBufferHook().transform(node, cfg());
        MethodNode init = node.methods.stream().filter(m -> m.name.equals("<init>")).findFirst().get();
        assertEquals(java.util.Arrays.asList(2097152, 131072, 131072, 262144), asked(init));
        new Analyzer<>(new BasicVerifier()).analyze(node.name, init);
    }
}
