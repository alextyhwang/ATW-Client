package com.atw.rebrand.skin;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

import com.atw.rebrand.hook.LunarMenuHook;
import com.atw.rebrand.hook.LunarNames;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipFile;
import net.weavemc.api.Hook;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.BasicVerifier;

class AccountListTest {
    private static final String SKIN = "com/atw/rebrand/skin/AccountList";

    private static ClassNode read(ZipFile zip, String name) throws Exception {
        ClassNode node = new ClassNode();
        new ClassReader(zip.getInputStream(zip.getEntry(name + ".class")).readAllBytes()).accept(node, ClassReader.SKIP_FRAMES);
        return node;
    }

    private static ZipFile pinned() throws Exception {
        String jar = System.getProperty("atw.lunarJar", "");
        Assumptions.assumeFalse(jar.isEmpty(), "set ATW_LUNAR_JAR to check the pinned jar");
        return new ZipFile(jar);
    }

    private static List<String> skinCalls(ClassNode node) {
        List<String> calls = new ArrayList<>();
        for (MethodNode method : node.methods) for (AbstractInsnNode insn : method.instructions.toArray())
            if (insn instanceof MethodInsnNode && ((MethodInsnNode) insn).owner.equals(SKIN)) calls.add(((MethodInsnNode) insn).name);
        return calls;
    }

    private static MethodNode draw(ClassNode node) {
        for (MethodNode method : node.methods) if (method.name.equals(LunarNames.DRAW) && method.desc.endsWith(";FFZ)V")) return method;
        throw new AssertionError("no drawing method");
    }

    @Test void switcherAsksTheSkinAndKeepsLunarsDrawing() throws Exception {
        try (ZipFile zip = pinned()) {
            ClassNode node = read(zip, LunarNames.ACCOUNT);
            int before = draw(node).instructions.size();
            new LunarMenuHook().transform(node, mock(Hook.AssemblerConfig.class));
            assertEquals(List.of("hold", "draw", "wheel"), skinCalls(node).stream().sorted((a, b) -> order(a) - order(b)).toList());
            assertTrue(draw(node).instructions.size() > before, "nothing of Lunar's own drawing is removed");
            assertEquals("hold", firstCall(draw(node)), "rows are in place before Lunar looks at the pointer");
            for (MethodNode method : node.methods) {
                method.maxStack += 16;
                new Analyzer<>(new BasicVerifier()).analyze(node.name, method);
            }
        }
    }

    private static int order(String call) { return List.of("hold", "draw", "wheel").indexOf(call); }

    private static String firstCall(MethodNode method) {
        for (AbstractInsnNode insn : method.instructions.toArray()) if (insn instanceof MethodInsnNode) return ((MethodInsnNode) insn).name;
        return "";
    }

    @Test void switcherWithoutTheScrollPanelIsLeftAlone() throws Exception {
        try (ZipFile zip = pinned()) {
            ClassNode node = read(zip, LunarNames.ACCOUNT);
            node.fields.removeIf(field -> field.name.equals(LunarNames.ACCOUNT_SCROLL));
            int before = draw(node).instructions.size();
            new LunarMenuHook().transform(node, mock(Hook.AssemblerConfig.class));
            assertEquals(before, draw(node).instructions.size());
            assertTrue(skinCalls(node).isEmpty());
        }
    }

    /** The parts the list reaches by reflection, which no hook checks. */
    @Test void rowsHaveTheButtonsAndDataTheListUses() throws Exception {
        try (ZipFile zip = pinned()) {
            ClassNode row = read(zip, LunarNames.ACCOUNT_ROW), header = read(zip, LunarNames.ACCOUNT_HEADER), account = read(zip, LunarNames.ACCOUNT_DATA);
            assertEquals(LunarNames.ACCOUNT_ROW, header.superName);
            assertEquals("L" + LunarNames.ICON_BUTTON + ";", field(row, LunarNames.ROW_REMOVE));
            assertEquals("L" + LunarNames.ICON_BUTTON + ";", field(header, LunarNames.HEADER_ADD));
            assertEquals("L" + LunarNames.ACCOUNT_DATA + ";", field(row, LunarNames.ROW_ACCOUNT));
            assertEquals("Ljava/util/List;", field(read(zip, read(zip, LunarNames.ACCOUNT).superName), LunarNames.PAGE_OPTIONS));
            for (String name : new String[]{LunarNames.ACCOUNT_PROFILE, LunarNames.ACCOUNT_FACE, LunarNames.ACCOUNT_VALID, "getAccessToken"})
                assertTrue(account.methods.stream().anyMatch(method -> method.name.equals(name) && method.desc.startsWith("()")), name);
        }
    }

    /** The question before removing stands in for the button's own action, which is read from this field. */
    @Test void theClickFieldIsTheOneTheSetterWrites() throws Exception {
        try (ZipFile zip = pinned()) {
            ClassNode component = read(zip, LunarNames.COMPONENT);
            String handler = field(component, LunarNames.CLICK);
            MethodNode setter = component.methods.stream().filter(m -> m.name.equals(LunarNames.SET_CLICK) && m.desc.equals("(" + handler + ")V")).findFirst().orElseThrow();
            List<String> written = new ArrayList<>();
            for (AbstractInsnNode insn : setter.instructions.toArray()) if (insn.getOpcode() == org.objectweb.asm.Opcodes.PUTFIELD) written.add(((FieldInsnNode) insn).name);
            assertEquals(List.of(LunarNames.CLICK), written);
            ClassNode action = read(zip, handler.substring(1, handler.length() - 1));
            assertTrue(action.methods.stream().anyMatch(m -> m.name.equals("accept") && m.desc.equals("(FFI)Z")));
        }
    }

    private static String field(ClassNode node, String name) {
        return node.fields.stream().filter(field -> field.name.equals(name)).findFirst().orElseThrow(() -> new AssertionError(name)).desc;
    }

    @Test void wheelMovesByWholeRowsAndStopsAtBothEnds() {
        assertEquals(1, AccountList.scrolled(0, -120, 9), "down");
        assertEquals(3, AccountList.scrolled(3, -120, 9), "last rows are already visible");
        assertEquals(0, AccountList.scrolled(0, 120, 9), "up");
        assertEquals(0, AccountList.scrolled(0, -120, 4), "everything fits");
    }
}
