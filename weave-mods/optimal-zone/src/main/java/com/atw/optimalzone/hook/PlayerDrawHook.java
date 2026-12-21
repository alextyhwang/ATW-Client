package com.atw.optimalzone.hook;

import com.atw.optimalzone.render.RenderOptions;
import net.weavemc.api.Hook;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Substitute only a contiguous group of part calls. Keep Lunar's surrounding pose and layer callbacks. */
public final class PlayerDrawHook extends Hook implements Opcodes {
    private static final String MODEL = "net/minecraft/client/model/";
    private static final String BATCH = "com/atw/optimalzone/render/SkinBatch";
    private static final String GL = "net/minecraft/client/renderer/GlStateManager";
    private static final String ENTITY = "net/minecraft/entity/Entity";
    private static final String RENDER = "(Lnet/minecraft/entity/Entity;FFFFFF)V";
    private static final String[] BODY = {"bipedHead", "bipedBody", "bipedRightArm", "bipedLeftArm",
            "bipedRightLeg", "bipedLeftLeg", "bipedHeadwear"};
    private static final String[] WEAR = {"bipedLeftLegwear", "bipedRightLegwear", "bipedLeftArmwear",
            "bipedRightArmwear", "bipedBodyWear"};

    public PlayerDrawHook() {
        super(MODEL + "ModelBiped", MODEL + "ModelPlayer");
    }

    @Override public void transform(ClassNode node, AssemblerConfig config) {
        if (!"1".equals(System.getenv("ATW_BODY_BATCH")) && !RenderOptions.GPU_BODY && !RenderOptions.GPU_OBSERVE) return;
        for (MethodNode m : node.methods) {
            if (m.name.equals("render") && m.desc.equals(RENDER)
                    && install(m, node.name, RenderOptions.JOIN_SKIN)) {
                config.computeFrames();
                System.out.println("[ATW Overlay] Installed skin batch in " + node.name);
            }
        }
    }

    static boolean install(MethodNode m, String owner) {
        return install(m, owner, false);
    }

    static boolean install(MethodNode m, String owner, boolean join) {
        boolean wear = owner.equals(MODEL + "ModelPlayer");
        if (!wear && !owner.equals(MODEL + "ModelBiped")) return false;
        String[] fields = wear ? WEAR : BODY;
        AbstractInsnNode begin = null, end = null;
        int matches = 0;
        for (AbstractInsnNode first : m.instructions) {
            if (first instanceof MethodInsnNode call && call.owner.equals("com/atw/optimalzone/render/SkinBatch"))
                return false;
            if (!load(first, ALOAD, 0)) continue;
            AbstractInsnNode last = group(first, owner, fields);
            if (last == null) continue;
            matches++;
            begin = first;
            end = last;
        }
        // ModelPlayer also has a child group before the adult branch.
        if (matches != (wear ? 2 : 1)) return false;
        LabelNode after = new LabelNode();
        InsnList check = new InsnList();
        if (join && compatible(m, owner, begin, end, wear)) {
            int slot = m.maxLocals++;
            if (wear) {
                wrapSuper(m, slot);
                check.add(new VarInsnNode(ILOAD, slot));
                check.add(new JumpInsnNode(IFNE, after));
            } else {
                InsnList enter = new InsnList();
                enter.add(new MethodInsnNode(INVOKESTATIC, BATCH, "claimJoin", "()Z", false));
                enter.add(new VarInsnNode(ISTORE, slot));
                m.instructions.insert(enter);
                LabelNode separate = new LabelNode();
                check.add(new VarInsnNode(ILOAD, slot));
                check.add(new JumpInsnNode(IFEQ, separate));
                check.add(new VarInsnNode(ALOAD, 0));
                check.add(new VarInsnNode(ALOAD, 1));
                check.add(new VarInsnNode(FLOAD, 7));
                check.add(new MethodInsnNode(INVOKESTATIC, BATCH, "drawJoined",
                        "(Ljava/lang/Object;Ljava/lang/Object;F)Z", false));
                check.add(new JumpInsnNode(IFNE, after));
                check.add(separate);
            }
        }
        check.add(new VarInsnNode(ALOAD, 0));
        check.add(new VarInsnNode(ALOAD, 1));
        check.add(new VarInsnNode(FLOAD, 7));
        check.add(new InsnNode(wear ? ICONST_1 : ICONST_0));
        check.add(new MethodInsnNode(INVOKESTATIC, "com/atw/optimalzone/render/SkinBatch", "draw",
                "(Ljava/lang/Object;Ljava/lang/Object;FZ)Z", false));
        check.add(new JumpInsnNode(IFNE, after));
        m.instructions.insertBefore(begin, check);
        m.instructions.insert(end, after);
        return true;
    }

    // The original super call is the sole producer of the result stored in this
    // local. Even if the other class was not transformed, endJoin returns false.
    private static void wrapSuper(MethodNode m, int slot) {
        AbstractInsnNode call = code(m.instructions.getFirst());
        for (int i = 0; i < 8; i++) call = code(call.getNext());
        LabelNode start = new LabelNode(), end = new LabelNode(), fail = new LabelNode(), done = new LabelNode();
        InsnList enter = new InsnList();
        enter.add(new MethodInsnNode(INVOKESTATIC, BATCH, "beginJoin", "()V", false));
        enter.add(start);
        m.instructions.insertBefore(call, enter);
        InsnList finish = new InsnList();
        finish.add(end);
        finish.add(new MethodInsnNode(INVOKESTATIC, BATCH, "endJoin", "()Z", false));
        finish.add(new VarInsnNode(ISTORE, slot));
        finish.add(new JumpInsnNode(GOTO, done));
        finish.add(fail);
        finish.add(new MethodInsnNode(INVOKESTATIC, BATCH, "endJoin", "()Z", false));
        finish.add(new InsnNode(POP));
        finish.add(new InsnNode(ATHROW));
        finish.add(done);
        m.instructions.insert(call, finish);
        m.tryCatchBlocks.add(new TryCatchBlockNode(start, end, fail, null));
    }

    // Match the adult path from entry through both matrix boundaries. The
    // child branch is never eligible and must jump past the entire adult group.
    private static boolean compatible(MethodNode m, String owner, AbstractInsnNode begin,
                                      AbstractInsnNode end, boolean wear) {
        if (!m.desc.equals(RENDER) || (m.access & ACC_STATIC) != 0 || !m.tryCatchBlocks.isEmpty()
                || m.maxLocals < 9) return false;
        Cursor c = new Cursor(m.instructions.getFirst());
        if (wear) {
            if (!c.args() || !c.call(INVOKESPECIAL, MODEL + "ModelBiped", "render", RENDER)) return false;
        } else {
            if (!c.local(ALOAD, 0) || !c.floats() || !c.local(ALOAD, 1)
                    || !c.call(INVOKEVIRTUAL, owner, "setRotationAngles", "(FFFFFFL" + ENTITY + ";)V")) return false;
        }
        if (!c.call(INVOKESTATIC, GL, "pushMatrix", "()V")) return false;
        if (!wear && !c.callback(owner)) return false;
        if (!c.local(ALOAD, 0) || !(c.take() instanceof FieldInsnNode f) || f.getOpcode() != GETFIELD
                || !f.owner.equals(owner) || !f.name.equals("isChild") || !f.desc.equals("Z")
                || !(c.take() instanceof JumpInsnNode adult) || adult.getOpcode() != IFEQ) return false;
        AbstractInsnNode tail = code(end.getNext());
        AbstractInsnNode sneak = code(adult.label);
        while (c.n != sneak) {
            AbstractInsnNode child = c.take();
            if (child == null || child == begin) return false;
            if (child instanceof JumpInsnNode j) {
                if (j.getOpcode() != GOTO || c.n != sneak || code(j.label) != tail) return false;
            } else if (c.n == sneak || child instanceof TableSwitchInsnNode || child instanceof LookupSwitchInsnNode)
                return false;
        }
        if (!c.local(ALOAD, 1) || !c.call(INVOKEVIRTUAL, ENTITY, "isSneaking", "()Z")
                || !(c.take() instanceof JumpInsnNode upright) || upright.getOpcode() != IFEQ
                || code(upright.label) != begin || !c.op(FCONST_0)
                || !(c.take() instanceof LdcInsnNode dy) || !Float.valueOf(.2f).equals(dy.cst)
                || !c.op(FCONST_0) || !c.call(INVOKESTATIC, GL, "translate", "(FFF)V") || c.n != begin)
            return false;
        c.n = tail;
        if (wear && !c.callback(owner)) return false;
        return c.call(INVOKESTATIC, GL, "popMatrix", "()V") && c.op(RETURN) && c.n == null;
    }

    private static AbstractInsnNode code(AbstractInsnNode n) {
        while (n != null && n.getOpcode() < 0) n = n.getNext();
        return n;
    }

    private static final class Cursor {
        AbstractInsnNode n;
        Cursor(AbstractInsnNode first) { n = code(first); }
        AbstractInsnNode take() {
            AbstractInsnNode current = n;
            if (current != null) n = code(current.getNext());
            return current;
        }
        boolean op(int opcode) { return n != null && take().getOpcode() == opcode; }
        boolean local(int opcode, int slot) { return load(take(), opcode, slot); }
        boolean floats() {
            for (int i = 2; i <= 7; i++) if (!local(FLOAD, i)) return false;
            return true;
        }
        boolean args() { return local(ALOAD, 0) && local(ALOAD, 1) && floats(); }
        boolean call(int opcode, String owner, String name, String desc) {
            return take() instanceof MethodInsnNode m && m.getOpcode() == opcode
                    && m.owner.equals(owner) && m.name.equals(name) && m.desc.equals(desc);
        }
        boolean callback(String owner) {
            return args() && op(ACONST_NULL) && take() instanceof MethodInsnNode handler
                    && handler.getOpcode() == INVOKESPECIAL && handler.owner.equals(owner)
                    && handler.name.endsWith("$lunar$onModelBipedRender")
                    && handler.desc.equals("(L" + ENTITY + ";FFFFFFLorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;)V");
        }
    }

    private static boolean load(AbstractInsnNode n, int op, int local) {
        return n instanceof VarInsnNode v && v.getOpcode() == op && v.var == local;
    }

    private static AbstractInsnNode group(AbstractInsnNode n, String owner, String[] fields) {
        MethodInsnNode end = null;
        for (String field : fields) {
            if (!load(n, ALOAD, 0) || !(n.getNext() instanceof FieldInsnNode f) || f.getOpcode() != GETFIELD
                    || !f.owner.equals(owner) || !f.name.equals(field) || !f.desc.equals("L" + MODEL + "ModelRenderer;")
                    || !load(f.getNext(), FLOAD, 7) || !(f.getNext().getNext() instanceof MethodInsnNode call)
                    || call.getOpcode() != INVOKEVIRTUAL || !call.owner.equals(MODEL + "ModelRenderer")
                    || !call.name.equals("render") || !call.desc.equals("(F)V")) return null;
            end = call;
            n = call.getNext();
            // Debug line boundaries are harmless. Reject frames and executable instructions.
            while (n instanceof LabelNode || n instanceof LineNumberNode) n = n.getNext();
        }
        return end;
    }
}
