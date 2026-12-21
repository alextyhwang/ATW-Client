package com.atw.optimalzone.hook;

import net.weavemc.api.Hook;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Substitute only a contiguous group of part calls. Keep Lunar's surrounding pose and layer callbacks. */
public final class PlayerDrawHook extends Hook implements Opcodes {
    private static final String MODEL = "net/minecraft/client/model/";
    private static final String[] BODY = {"bipedHead", "bipedBody", "bipedRightArm", "bipedLeftArm",
            "bipedRightLeg", "bipedLeftLeg", "bipedHeadwear"};
    private static final String[] WEAR = {"bipedLeftLegwear", "bipedRightLegwear", "bipedLeftArmwear",
            "bipedRightArmwear", "bipedBodyWear"};

    public PlayerDrawHook() {
        super(MODEL + "ModelBiped", MODEL + "ModelPlayer");
    }

    @Override public void transform(ClassNode node, AssemblerConfig config) {
        if (!"1".equals(System.getenv("ATW_BODY_BATCH"))) return;
        for (MethodNode m : node.methods) {
            if (m.name.equals("render") && m.desc.equals("(Lnet/minecraft/entity/Entity;FFFFFF)V")
                    && install(m, node.name)) {
                config.computeFrames();
                System.out.println("[ATW Overlay] Installed skin batch in " + node.name);
            }
        }
    }

    static boolean install(MethodNode m, String owner) {
        boolean wear = owner.equals(MODEL + "ModelPlayer");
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
