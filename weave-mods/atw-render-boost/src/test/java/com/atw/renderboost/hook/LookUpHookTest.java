package com.atw.renderboost.hook;

import static org.junit.jupiter.api.Assertions.*;

import java.io.InputStream;
import java.nio.file.*;
import java.util.function.Predicate;
import java.util.zip.*;
import org.junit.jupiter.api.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;

public class LookUpHookTest {
    @Test void otherClassesAreLeftAlone() {
        for (Predicate<ClassNode> change : java.util.Arrays.<Predicate<ClassNode>>asList(LookUpHook::data, LookUpHook::chunks, LookUpHook::stand, PictureHook::all, PictureHook::file, PictureHook::made, ActiveChunkHook::visits, StatHook::change, ChatHook::chat, ChatHook::world, AnimationHook::hand, LaterHook::world, LaterHook::chunks)) {
            ClassNode node = new ClassNode();
            node.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, "Other", null, "java/lang/Object", null);
            for (String name : new String[]{"update", "updateBlocks"}) {
                MethodVisitor code = node.visitMethod(Opcodes.ACC_PUBLIC, name, "()V", null, null);
                code.visitInsn(Opcodes.RETURN);
                code.visitMaxs(0, 1);
            }
            assertFalse(change.test(node));
            assertEquals(2, node.methods.size());
            assertEquals(0, node.fields.size() + node.interfaces.size());
        }
    }

    /** Lunar's finished classes, from a package's bake.cache. They may not be published, so without them this is left out. */
    @Test void lunarsRealClassesFit() throws Exception {
        String store = System.getenv("ATW_BAKED");
        Assumptions.assumeTrue(store != null && Files.isRegularFile(Paths.get(store)), "no ATW_BAKED");
        try (ZipFile zip = new ZipFile(store)) {
            fits(zip, LookUpHook.DATA, LookUpHook::data);
            fits(zip, LookUpHook.CHUNKS, LookUpHook::chunks);
            fits(zip, LookUpHook.STAND, LookUpHook::stand);
            fits(zip, PictureHook.ALL, PictureHook::all);
            fits(zip, PictureHook.FILE, PictureHook::file);
            fits(zip, PictureHook.MADE, PictureHook::made);
            fits(zip, ActiveChunkHook.CLIENT, ActiveChunkHook::visits);
            fits(zip, StatHook.HUD, StatHook::change);
            fits(zip, ChatHook.CHAT, ChatHook::chat);
            fits(zip, ChatHook.VIEW, ChatHook::world);
            fits(zip, LaterHook.WORLD, LaterHook::world);
            fits(zip, LaterHook.CHUNKS, LaterHook::chunks);
            fits(zip, AnimationHook.COMPASS, AnimationHook::hand);
            fits(zip, AnimationHook.CLOCK, AnimationHook::hand);
        }
    }

    private static void fits(ZipFile zip, String name, Predicate<ClassNode> change) throws Exception {
        ZipEntry entry = zip.getEntry(name.replace('/', '.'));
        assertNotNull(entry, name);
        ClassNode node = new ClassNode();
        try (InputStream in = zip.getInputStream(entry)) { new ClassReader(in).accept(node, 0); }
        assertTrue(change.test(node), name);
        for (MethodNode method : node.methods) if ((method.access & Opcodes.ACC_ABSTRACT) == 0) new Analyzer<BasicValue>(new BasicVerifier()).analyze(node.name, method);
        assertFalse(change.test(node), name + " twice");
    }
}
