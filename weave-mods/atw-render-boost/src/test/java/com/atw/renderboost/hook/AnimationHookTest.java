package com.atw.renderboost.hook;

import static org.junit.jupiter.api.Assertions.*;

import java.io.InputStream;
import java.nio.file.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;

class AnimationHookTest implements Opcodes {
    private static final String OURS = "com/atw/renderboost/Animations", UTIL = "net/minecraft/client/renderer/texture/TextureUtil";

    private static ClassNode map(boolean picture) {
        ClassNode node = new ClassNode();
        node.visit(V1_8, ACC_PUBLIC, AnimationHook.MAP, null, "net/minecraft/client/renderer/texture/AbstractTexture", null);
        MethodVisitor code = node.visitMethod(ACC_PUBLIC, "updateAnimations", "()V", null, null);
        code.visitInsn(ICONST_5);
        code.visitMethodInsn(INVOKESTATIC, UTIL, "bindTexture", "(I)V", false);
        for (int i = 0; i < 2; i++) {
            if (i == 1) { code.visitMethodInsn(INVOKESTATIC, "net/optifine/Config", "isMultiTexture", "()Z", false); code.visitInsn(POP); }
            if (!picture) continue;
            code.visitInsn(ACONST_NULL);
            code.visitTypeInsn(CHECKCAST, AnimationHook.SPRITE);
            code.visitMethodInsn(INVOKEVIRTUAL, AnimationHook.SPRITE, "updateAnimation", "()V", false);
        }
        code.visitInsn(RETURN);
        code.visitMaxs(1, 1);
        MethodVisitor made = node.visitMethod(ACC_PUBLIC, "loadTextureAtlas", "(Lnet/minecraft/client/resources/IResourceManager;)V", null, null);
        made.visitInsn(RETURN);
        made.visitMaxs(0, 2);
        return node;
    }

    private static String calls(MethodNode method) {
        StringBuilder all = new StringBuilder();
        for (AbstractInsnNode insn : method.instructions) if (insn instanceof MethodInsnNode && !((MethodInsnNode) insn).owner.startsWith("java/")) all.append(((MethodInsnNode) insn).name).append(' ');
        return all.toString();
    }

    @Test void onlyTheTexturesOwnPicturesAreKeptForLater() {
        ClassNode node = map(true);
        assertTrue(AnimationHook.map(node));
        assertEquals("open bindTexture updateAnimation close isMultiTexture updateAnimation ", calls(node.methods.get(0)));
        assertEquals("forget forget ", calls(node.methods.get(1)), "only a new texture makes the waiting ones worthless");
        assertFalse(AnimationHook.map(map(false)));
        ClassNode other = map(true);
        other.methods.remove(1);
        assertFalse(AnimationHook.map(other), "nobody would say when the texture is new");
        assertEquals("bindTexture updateAnimation isMultiTexture updateAnimation ", calls(other.methods.get(0)), "left as it was");
        assertFalse(AnimationHook.sprite(map(true)), "nothing is sent there");
    }

    /** Lunar's finished classes, from a package's bake.cache. They may not be published, so without them this is left out. */
    @Test void lunarsRealClassesAreTheExpectedOnes() throws Exception {
        String store = System.getenv("ATW_BAKED");
        Assumptions.assumeTrue(store != null && Files.isRegularFile(Paths.get(store)), "no ATW_BAKED");
        try (ZipFile zip = new ZipFile(store)) {
            ClassNode map = read(zip, AnimationHook.MAP), sprite = read(zip, AnimationHook.SPRITE);
            assertTrue(AnimationHook.map(map));
            assertTrue(map.methods.stream().anyMatch(method -> method.name.contains("loadTextureAtlas") && calls(method).startsWith("forget ")));
            assertTrue(AnimationHook.sprite(sprite));
            assertTrue(sprite.methods.stream().anyMatch(method -> method.name.contains("clearFramesTextureData") && calls(method).startsWith("learn ")));
            for (ClassNode node : new ClassNode[]{map, sprite}) for (MethodNode method : node.methods) {
                boolean ours = false;
                for (AbstractInsnNode insn : method.instructions) if (insn instanceof MethodInsnNode && ((MethodInsnNode) insn).owner.startsWith("com/atw/")) ours = true;
                if (ours) new Analyzer<BasicValue>(new BasicVerifier()).analyze(node.name, method);
            }
            for (MethodNode method : map.methods) if (method.name.equals("updateAnimations")) assertTrue(calls(method).matches(".*open bindTexture isTerrainAnimationActive updateAnimation isAnimationActive close isMultiTexture .*"), calls(method));
        }
    }

    private static ClassNode read(ZipFile zip, String name) throws Exception {
        ZipEntry entry = zip.getEntry(name.replace('/', '.'));
        assertNotNull(entry, name);
        try (InputStream in = zip.getInputStream(entry)) {
            ClassNode node = new ClassNode();
            new ClassReader(in).accept(node, 0);
            return node;
        }
    }
}
