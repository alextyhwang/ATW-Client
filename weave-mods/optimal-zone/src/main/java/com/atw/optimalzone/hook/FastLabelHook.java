package com.atw.optimalzone.hook;

import com.atw.optimalzone.render.RenderOptions;
import net.weavemc.api.Hook;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

/** Specialize Lunar's component formatting and single POSITION_COLOR label quad. */
public final class FastLabelHook extends Hook implements Opcodes {
    static final String DRAW = "com/atw/optimalzone/render/FastLabel";
    private static final String RENDER = "net/minecraft/client/renderer/";
    private static final String WORLD = RENDER + "WorldRenderer";
    private static final String GL = RENDER + "GlStateManager";
    private static final String COMPONENT = "net/kyori/adventure/text/Component";
    private static final String COLOR = "net/kyori/adventure/text/format/TextColor";

    public FastLabelHook() {
        super(RENDER + "entity/RendererLivingEntity", LabelRootHook.PLAYER, LabelRootHook.CLIENT,
                LabelRootHook.REMOTE, LabelBridgeHook.LIVING, LabelBridgeHook.ENTITY);
    }

    @Override public void transform(ClassNode node, AssemblerConfig config) {
        if (!node.name.equals(RENDER + "entity/RendererLivingEntity")) {
            if (RenderOptions.FAST_LABEL_ROOT || RenderOptions.CACHE_LABEL_BRIDGE) LabelRootHook.mark(node);
            if (RenderOptions.CACHE_LABEL_BRIDGE) LabelBridgeHook.mark(node);
            return;
        }
        for (MethodNode m : node.methods) {
            if (RenderOptions.CACHE_LABEL_BRIDGE && LabelBridgeHook.install(m)) {
                config.computeFrames();
                System.out.println("[ATW Overlay] Installed Lunar label bridge cache");
            }
            if (RenderOptions.FAST_LABEL_ROOT && LabelRootHook.install(m)) {
                config.computeFrames();
                System.out.println("[ATW Overlay] Installed Lunar label root check");
            }
            if (RenderOptions.FAST_LABELS && m.name.endsWith("impl$drawLabel") && m.desc.equals(
                    "(Lnet/minecraft/entity/EntityLivingBase;Lnet/kyori/adventure/text/TextComponent;DDDZ)D")
                    && install(m)) {
                if (format(m)) System.out.println("[ATW Overlay] Installed Lunar label formatting cache");
                config.computeFrames();
                System.out.println("[ATW Overlay] Installed direct Lunar label backgrounds");
            }
        }
    }

    static boolean format(MethodNode m) {
        MethodInsnNode width = null, first = null, second = null;
        for (AbstractInsnNode n : m.instructions) {
            if (!(n instanceof MethodInsnNode call)) continue;
            if (call.owner.equals(DRAW) && call.name.equals("lookup")) return false;
            if (!call.owner.startsWith("com/moonsworth/lunar/")) continue;
            if (call.getOpcode() == INVOKESTATIC && call.name.equals("getTextWidth")) {
                if (width != null) return false;
                width = call;
            }
            if (call.getOpcode() != INVOKEINTERFACE || !componentDraw(call.desc)) continue;
            if (first == null) first = call;
            else if (second == null) second = call;
            else return false;
        }
        if (width == null || width.itf || first == null || second == null || !first.name.equals("bridge$drawString")
                || first.name.equals(second.name)
                || !first.desc.equals(second.desc) || !first.owner.equals(second.owner)
                || !width.desc.equals("(L" + COMPONENT + ";L" + first.owner + ";)F")) return false;
        int base = m.maxLocals;
        m.maxLocals += 8;
        for (MethodInsnNode call : new MethodInsnNode[]{first, second}) {
            InsnList code = new InsnList();
            LabelNode original = new LabelNode(), ready = new LabelNode(), done = new LabelNode();
            int[] loads = {ALOAD, ALOAD, ALOAD, FLOAD, FLOAD, ILOAD, ILOAD};
            int[] stores = {ASTORE, ASTORE, ASTORE, FSTORE, FSTORE, ISTORE, ISTORE};
            for (int i = 6; i >= 0; i--) code.add(new VarInsnNode(stores[i], base + i));
            code.add(new VarInsnNode(ALOAD, base));
            code.add(new VarInsnNode(ALOAD, base + 2));
            code.add(new LdcInsnNode(Type.getObjectType(width.owner)));
            code.add(new LdcInsnNode(Type.getObjectType(first.owner)));
            code.add(new LdcInsnNode(Type.getArgumentTypes(first.desc)[0]));
            code.add(new LdcInsnNode(second.name));
            code.add(new MethodInsnNode(INVOKESTATIC, DRAW, "supports",
                    "(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Class;Ljava/lang/Class;Ljava/lang/Class;Ljava/lang/String;)Z", false));
            code.add(new JumpInsnNode(IFEQ, original));
            code.add(new VarInsnNode(ALOAD, base + 2));
            code.add(new MethodInsnNode(INVOKESTATIC, DRAW, "lookup", "(Ljava/lang/Object;)Ljava/lang/String;", false));
            code.add(new VarInsnNode(ASTORE, base + 7));
            code.add(new VarInsnNode(ALOAD, base + 7));
            code.add(new JumpInsnNode(IFNONNULL, ready));
            code.add(new VarInsnNode(ALOAD, base + 2));
            code.add(new InsnNode(DUP));
            code.add(new MethodInsnNode(INVOKESTATIC, width.owner, "getTextContentForRendering",
                    "(L" + COMPONENT + ";)Ljava/lang/String;", false));
            code.add(new InsnNode(DUP));
            code.add(new VarInsnNode(ASTORE, base + 7));
            code.add(new MethodInsnNode(INVOKESTATIC, DRAW, "save", "(Ljava/lang/Object;Ljava/lang/String;)V", false));
            code.add(ready);
            // Both the component shadow and normal bridges use the root RGB only for color -1.
            LabelNode draw = new LabelNode();
            code.add(new VarInsnNode(ILOAD, base + 5));
            code.add(new InsnNode(ICONST_M1));
            code.add(new JumpInsnNode(IF_ICMPNE, draw));
            code.add(new VarInsnNode(ALOAD, base + 2));
            code.add(new MethodInsnNode(INVOKEINTERFACE, COMPONENT, "color", "()L" + COLOR + ";", true));
            code.add(new JumpInsnNode(IFNULL, draw));
            code.add(new VarInsnNode(ALOAD, base + 2));
            code.add(new MethodInsnNode(INVOKEINTERFACE, COMPONENT, "color", "()L" + COLOR + ";", true));
            code.add(new MethodInsnNode(INVOKEINTERFACE, COLOR, "value", "()I", true));
            code.add(new VarInsnNode(ISTORE, base + 5));
            code.add(draw);
            for (int i = 0; i < 7; i++) code.add(new VarInsnNode(loads[i], base + (i == 2 ? 7 : i)));
            code.add(new MethodInsnNode(INVOKEINTERFACE, call.owner, call.name,
                    call.desc.replace("L" + COMPONENT + ";", "Ljava/lang/String;"), true));
            code.add(new JumpInsnNode(GOTO, done));
            code.add(original);
            for (int i = 0; i < 7; i++) code.add(new VarInsnNode(loads[i], base + i));
            m.instructions.insertBefore(call, code);
            m.instructions.insert(call, done);
        }
        return true;
    }

    private static boolean componentDraw(String desc) {
        return desc.startsWith("(Lcom/moonsworth/lunar/") && desc.endsWith(";L" + COMPONENT + ";FFIZ)F")
                && Type.getArgumentTypes(desc).length == 6;
    }

    static boolean install(MethodNode m) {
        MethodInsnNode start = null;
        for (AbstractInsnNode n : m.instructions) {
            if (!(n instanceof MethodInsnNode call)) continue;
            if (call.owner.equals(DRAW)) return false;
            if (call.owner.equals(GL) && call.name.equals("disableTexture2D")) {
                if (start != null) return false;
                start = call;
            }
        }
        if (start == null) return false;
        Cursor c = new Cursor(start);
        if (!c.load(ALOAD, 14) || !c.small(7) || !(c.take() instanceof FieldInsnNode f)
                || f.getOpcode() != GETSTATIC || !f.owner.equals(RENDER + "vertex/DefaultVertexFormats")
                || !f.name.equals("POSITION_COLOR")
                || !c.call(WORLD, "begin", "(IL" + RENDER + "vertex/VertexFormat;)V")) return false;
        for (int i = 0; i < 4; ++i) {
            boolean left = i < 2;
            if (!c.load(ALOAD, 14) || !c.load(ILOAD, 18) || (left && !c.op(INEG))
                    || !c.op(ICONST_1, left ? ISUB : IADD, I2D) || !c.load(ILOAD, 17)
                    || !c.badgeOffset() || !c.op(left ? DSUB : DADD)
                    || !(i == 0 || i == 3 ? c.op(ICONST_M1) : c.small(8))
                    || !c.load(ILOAD, 15) || !c.op(IADD, I2D, DCONST_0)
                    || !c.call(WORLD, "pos", "(DDD)L" + WORLD + ";")
                    || !c.op(FCONST_0, FCONST_0, FCONST_0) || !c.load(FLOAD, 10)
                    || !c.call(WORLD, "color", "(FFFF)L" + WORLD + ";")
                    || !c.call(WORLD, "endVertex", "()V")) return false;
        }
        if (!c.load(ALOAD, 13) || !c.call(RENDER + "Tessellator", "draw", "()V")) return false;
        AbstractInsnNode draw = c.current;
        if (!c.call(GL, "enableTexture2D", "()V")) return false;

        LabelNode done = new LabelNode();
        InsnList fast = new InsnList();
        fast.add(new VarInsnNode(ALOAD, 14)); // Lunar's actual tessellator buffer
        fast.add(new VarInsnNode(ILOAD, 18)); // half width
        fast.add(new VarInsnNode(ILOAD, 15)); // vertical offset
        fast.add(new VarInsnNode(ILOAD, 17)); // badge
        fast.add(new VarInsnNode(FLOAD, 10)); // opacity
        fast.add(new MethodInsnNode(INVOKESTATIC, DRAW, "background", "(Ljava/lang/Object;IIZF)Z", false));
        fast.add(new JumpInsnNode(IFNE, done));
        m.instructions.insert(start, fast);
        m.instructions.insert(draw, done);
        return true;
    }

    static final class Cursor {
        AbstractInsnNode current;
        Cursor(AbstractInsnNode n) { current = n; }
        AbstractInsnNode take() {
            do { current = current.getNext(); } while (current != null && current.getOpcode() < 0);
            return current;
        }
        boolean op(int... codes) {
            for (int code : codes) if (take() == null || current.getOpcode() != code) return false;
            return true;
        }
        boolean load(int op, int slot) {
            return take() instanceof VarInsnNode v && v.getOpcode() == op && v.var == slot;
        }
        boolean small(int value) {
            return take() instanceof IntInsnNode i && i.getOpcode() == BIPUSH && i.operand == value;
        }
        boolean badgeOffset() {
            if (!(take() instanceof JumpInsnNode absent) || absent.getOpcode() != IFEQ || !small(6)
                    || !(take() instanceof JumpInsnNode end) || end.getOpcode() != GOTO) return false;
            return op(ICONST_0) && new Cursor(absent.label).take() == current
                    && op(I2D) && new Cursor(end.label).take() == current;
        }
        boolean call(String owner, String name, String desc) {
            return take() instanceof MethodInsnNode n && n.owner.equals(owner)
                    && n.name.equals(name) && n.desc.equals(desc);
        }
        boolean call(int opcode, String owner, String name, String desc) {
            return call(owner, name, desc) && current.getOpcode() == opcode;
        }
        boolean type(int opcode, String name) {
            return take() instanceof TypeInsnNode n && n.getOpcode() == opcode && n.desc.equals(name);
        }
    }
}
