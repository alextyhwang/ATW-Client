package com.atw.renderboost.hook;

import static org.junit.jupiter.api.Assertions.*;

import com.atw.renderboost.tick.LessWork;
import java.io.InputStream;
import java.nio.file.*;
import java.util.function.Predicate;
import java.util.zip.*;
import org.junit.jupiter.api.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;

public class LessWorkHookTest {
    @BeforeEach void off() { LessWork.letters = LessWork.lines = false; }

    /** A line with scrambled text goes after each tick as before, or it would stand still. */
    @Test void linesAreLookedForOnceASecondUnlessOneIsScrambled() {
        int looks = 0;
        for (int tick = 0; tick < 200; tick++) if (LessWork.linesNow(tick, false)) looks++;
        assertEquals(200, looks, "off");
        LessWork.lines = true;
        looks = 0;
        for (int tick = 0; tick < 200; tick++) if (LessWork.linesNow(tick, false)) looks++;
        assertEquals(10, looks);
        for (int tick = 0; tick < 200; tick++) assertTrue(LessWork.linesNow(tick, true));
    }

    @Test void otherClassesAreLeftAlone() {
        for (Predicate<ClassNode> change : java.util.Arrays.<Predicate<ClassNode>>asList(LessWorkHook::letters, LessWorkHook::lines, LessWorkHook::clouds)) {
            ClassNode node = new ClassNode();
            node.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, "Other", null, "java/lang/Object", null);
            for (String[] name : new String[][]{{"tick", "()V"}, {"renderStringAtPos", "(Ljava/lang/String;ZI)V"}}) {
                MethodVisitor code = node.visitMethod(Opcodes.ACC_PUBLIC, name[0], name[1], null, null);
                code.visitInsn(Opcodes.RETURN);
                code.visitMaxs(0, 4);
            }
            assertFalse(change.test(node));
            assertEquals(2, node.methods.size());
            assertEquals(0, node.fields.size());
        }
    }

    /** As Lunar's font: new letters in each tick, now only when somebody reads them. */
    public static class Letters {
        public static int made;
        private String kept;
        public void tick() {
            StringBuilder all = new StringBuilder();
            for (int i = 0; i < 40; i++) all.append((char) ('a' + java.util.concurrent.ThreadLocalRandom.current().nextInt(26)));
            made++;
            kept = all.toString();
        }
        public String read() { return kept; }
    }

    @Test void lettersAreNewInEachTickButOnlyMadeWhenRead() throws Exception {
        ClassNode node = new ClassNode();
        try (InputStream in = Letters.class.getResourceAsStream("LessWorkHookTest$Letters.class")) { new ClassReader(in).accept(node, 0); }
        for (MethodNode method : node.methods) if (method.name.equals("tick")) for (AbstractInsnNode insn : method.instructions.toArray()) if (insn.getOpcode() == Opcodes.PUTSTATIC) {
            // The count is the test's own: the hook expects one thing to be kept.
            method.instructions.insert(insn, new MethodInsnNode(Opcodes.INVOKESTATIC, "com/atw/renderboost/hook/LessWorkHookTest", "made", "(I)V", false));
            method.instructions.remove(insn);
        }
        assertTrue(LessWorkHook.letters(node));
        ClassWriter to = new ClassWriter(0);
        node.accept(to);
        byte[] code = to.toByteArray();
        Class<?> changed = new ClassLoader(getClass().getClassLoader()) { Class<?> make() { return defineClass(node.name.replace('/', '.'), code, 0, code.length); } }.make();
        Object font = changed.getDeclaredConstructor().newInstance();
        LessWork.letters = true;
        made = 0;
        for (int i = 0; i < 50; i++) changed.getMethod("tick").invoke(font);
        assertEquals(0, made, "nobody read any");
        Object first = changed.getMethod("read").invoke(font);
        assertEquals(40, ((String) first).length());
        assertSame(first, changed.getMethod("read").invoke(font), "the same within a tick");
        changed.getMethod("tick").invoke(font);
        assertNotEquals(first, changed.getMethod("read").invoke(font));
        assertEquals(2, made);
        LessWork.letters = false;
        changed.getMethod("tick").invoke(font);
        assertEquals(3, made, "off: in the tick itself");
    }

    private static int made;
    public static void made(int ignored) { made++; }

    /** Lunar's finished classes, from a package's bake.cache. They may not be published, so without them this is left out. */
    @Test void lunarsRealClassesFit() throws Exception {
        String store = System.getenv("ATW_BAKED");
        Assumptions.assumeTrue(store != null && Files.isRegularFile(Paths.get(store)), "no ATW_BAKED");
        try (ZipFile zip = new ZipFile(store)) {
            fits(zip, LessWorkHook.FONT, LessWorkHook::lines);
            fits(zip, LessWorkHook.CLOUD, LessWorkHook::clouds);
            fits(zip, LessWorkHook.LETTERS, LessWorkHook::letters);
        }
    }

    private static void fits(ZipFile zip, String name, Predicate<ClassNode> change) throws Exception {
        ZipEntry entry = zip.getEntry(name.replace('/', '.'));
        assertNotNull(entry, name);
        ClassNode node = new ClassNode();
        try (InputStream in = zip.getInputStream(entry)) { new ClassReader(in).accept(node, 0); }
        assertTrue(change.test(node), name);
        for (MethodNode method : node.methods) if (method.name.equals("tick") || method.name.startsWith("atw$") || method.name.equals("renderStringAtPos") || method.name.equals("onUpdate"))
            new Analyzer<BasicValue>(new BasicVerifier()).analyze(node.name, method);
    }
}
