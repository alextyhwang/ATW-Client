package com.atw.rebrand.hook;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

import java.io.File;
import java.util.zip.ZipFile;
import net.weavemc.api.Hook;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;

/** Optional: point ATW_BAKED at the package's bake.cache, which has the game's classes with Lunar's changes in them. */
class MarkHookTest {
    @Test void lunarsIconGoesAndOursComes() throws Exception {
        String jar = System.getProperty("atw.baked", "");
        Assumptions.assumeTrue(!jar.isEmpty() && new File(jar).isFile(), "ATW_BAKED not set");
        // Lunar's questions to its table, our mark, our letters.
        Object[][] places = {{MarkHook.LIVING, 2, 1, 0}, {MarkHook.LIST, 1, 1, 0}, {MarkHook.FONT, 0, 0, 2}, {LunarNames.LIST_MOD, 2, 0, 0}, {LunarNames.SECOND_LABEL, 1, 0, 0}};
        try (ZipFile zip = new ZipFile(jar)) {
            for (Object[] place : places) {
                String name = (String) place[0];
                ClassNode node = new ClassNode();
                new ClassReader(zip.getInputStream(zip.getEntry(name.replace('/', '.')))).accept(node, 0);
                new MarkHook().transform(node, mock(Hook.AssemblerConfig.class));
                assertEquals(place[1], calls(node, "theirs") + calls(node, "entry"), name);
                assertEquals(place[2], Math.min(1, calls(node, "label") + calls(node, "listed")), name);
                assertEquals(place[3], Math.min(1, calls(node, "widths")) + Math.min(1, calls(node, "page")), name);
                for (MethodNode method : node.methods) if (calls(method) > 0) { method.maxStack += 4; new Analyzer<>(new BasicVerifier()).analyze(node.name, method); }
            }
        }
    }

    private static int calls(MethodNode method) { int n = 0; for (AbstractInsnNode i : method.instructions) if (i instanceof MethodInsnNode c && c.owner.endsWith("marks/NameMarks")) n++; return n; }

    private static int calls(ClassNode node, String name) {
        int n = 0;
        for (MethodNode method : node.methods) for (AbstractInsnNode i : method.instructions) if (i instanceof MethodInsnNode c && c.owner.endsWith("marks/NameMarks") && c.name.equals(name)) n++;
        return n;
    }
}
