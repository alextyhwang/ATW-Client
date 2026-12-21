package com.atw.optimalzone.hook;

import com.atw.optimalzone.render.FastLabel;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

import static org.junit.jupiter.api.Assertions.*;

class FastLabelHookTest implements Opcodes {
    @Test void reuseRequiresEqualContentAndStyleEvenOnHashCollision() {
        record Label(String content, int style) {
            @Override public int hashCode() { return 7; }
        }
        var plain = new Label("Alex", 0);
        var bold = new Label("Alex", 1);
        FastLabel.save(plain, "Alex");
        assertEquals("Alex", FastLabel.lookup(new Label("Alex", 0)));
        assertNull(FastLabel.lookup(bold));
        assertNull(FastLabel.lookup(new Label("Other", 0)));
        FastLabel.save(bold, "§lAlex§r");
        assertNull(FastLabel.lookup(plain));
        assertEquals("§lAlex§r", FastLabel.lookup(bold));
        FastLabel.clear();
        assertNull(FastLabel.lookup(bold));
    }

    @Test void badgeSpacingChecksBothBranchDestinations() {
        InsnList code = new InsnList();
        LabelNode start = new LabelNode(), absent = new LabelNode(), end = new LabelNode();
        JumpInsnNode branch = new JumpInsnNode(IFEQ, absent), skip = new JumpInsnNode(GOTO, end);
        code.add(start);
        code.add(branch);
        code.add(new IntInsnNode(BIPUSH, 6));
        code.add(skip);
        code.add(absent);
        code.add(new InsnNode(ICONST_0));
        code.add(end);
        code.add(new InsnNode(I2D));
        assertTrue(new FastLabelHook.Cursor(start).badgeOffset());
        branch.label = end;
        assertFalse(new FastLabelHook.Cursor(start).badgeOffset());
        branch.label = absent;
        skip.label = absent;
        assertFalse(new FastLabelHook.Cursor(start).badgeOffset());
    }

    @Test void incompatibleMatricesRetainOriginalCode() {
        MethodNode m = new MethodNode();
        String font = "com/moonsworth/lunar/Font";
        String component = "Lnet/kyori/adventure/text/Component;";
        m.instructions.add(new MethodInsnNode(INVOKESTATIC, "com/moonsworth/lunar/Format",
                "getTextWidth", "(" + component + "L" + font + ";)F", false));
        for (String name : new String[]{"bridge$drawString", "drawWithShadow"}) {
            String matrix = name.equals("drawWithShadow") ? "MatrixB" : "MatrixA";
            m.instructions.add(new MethodInsnNode(INVOKEINTERFACE, font, name,
                    "(Lcom/moonsworth/lunar/" + matrix + ";" + component + "FFIZ)F", true));
        }
        assertFalse(FastLabelHook.format(m));
        assertEquals(3, m.instructions.size());
    }

    @Test void bothPassesKeepComponentFallbackAndDistinctStringDraws() {
        String font = "com/moonsworth/lunar/Font";
        String component = "Lnet/kyori/adventure/text/Component;";
        String desc = "(Lcom/moonsworth/lunar/Matrix;" + component + "FFIZ)F";
        MethodNode m = new MethodNode();
        m.instructions.add(new MethodInsnNode(INVOKESTATIC, "com/moonsworth/lunar/Format",
                "getTextWidth", "(" + component + "L" + font + ";)F", false));
        m.instructions.add(new MethodInsnNode(INVOKEINTERFACE, font, "bridge$drawString", desc, true));
        assertFalse(FastLabelHook.format(m));
        m.instructions.add(new MethodInsnNode(INVOKEINTERFACE, font, "drawWithShadow", desc, true));
        assertTrue(FastLabelHook.format(m));
        assertFalse(FastLabelHook.format(m));
        StringBuilder calls = new StringBuilder();
        for (AbstractInsnNode n : m.instructions) {
            if (n instanceof MethodInsnNode call && call.owner.equals(font)) {
                calls.append(call.name).append(call.desc.equals(desc) ? "(component)" : "(string)");
            }
        }
        assertEquals("bridge$drawString(string)bridge$drawString(component)"
                + "drawWithShadow(string)drawWithShadow(component)", calls.toString());
    }
}
