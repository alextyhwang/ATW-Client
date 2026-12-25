package com.atw.optimalzone.hook;

import net.weavemc.api.Hook;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

/** Keep Lunar's original width call in place on every miss. Neither depth pass is redirected. */
public final class LabelWidthHook extends Hook implements Opcodes {
    private static final String CACHE = "com/atw/optimalzone/render/LabelWidths";
    private static final String FONT = "net/minecraft/client/gui/FontRenderer";
    private static final String LIVING = "net/minecraft/client/renderer/entity/RendererLivingEntity";

    public LabelWidthHook() {
        super(LIVING, FONT);
    }

    @Override public void transform(ClassNode node, AssemblerConfig config) {
        String override = System.getenv("ATW_NAME_WIDTH");
        if (override == null ? !com.atw.optimalzone.render.RenderOptions.fast() : !"1".equals(override)) return;
        for (MethodNode m : node.methods) {
            if (node.name.equals(FONT)) {
                if (m.name.equals("onResourceManagerReload") || m.name.equals("setUnicodeFlag")
                        || m.name.equals("setBidiFlag")) {
                    m.instructions.insert(new MethodInsnNode(INVOKESTATIC, CACHE, "clear", "()V", false));
                }
            } else if (m.name.endsWith("impl$drawLabel") && m.desc.equals(
                    "(Lnet/minecraft/entity/EntityLivingBase;Lnet/kyori/adventure/text/TextComponent;DDDZ)D")
                    && install(m)) {
                config.computeFrames();
                System.out.println("[ATW Overlay] Installed Lunar label width cache");
            }
        }
    }

    static boolean install(MethodNode m) {
        MethodInsnNode width = null;
        for (AbstractInsnNode n : m.instructions) {
            if (!(n instanceof MethodInsnNode call)) continue;
            if (call.owner.equals(CACHE)) return false;
            if (call.getOpcode() != INVOKESTATIC || !call.name.equals("getTextWidth")
                    || !call.owner.startsWith("com/moonsworth/lunar/")
                    || !call.desc.startsWith("(Lnet/kyori/adventure/text/Component;Lcom/moonsworth/lunar/")
                    || !call.desc.endsWith(";)F") || Type.getArgumentTypes(call.desc).length != 2)
                continue;
            if (width != null) return false;
            width = call;
        }
        if (width == null) return false;
        int tmp = m.maxLocals++;
        LabelNode miss = new LabelNode(), done = new LabelNode();
        InsnList lookup = new InsnList();
        lookup.add(new InsnNode(DUP2));
        lookup.add(new MethodInsnNode(INVOKESTATIC, CACHE, "lookup", "(Ljava/lang/Object;Ljava/lang/Object;)F", false));
        lookup.add(new VarInsnNode(FSTORE, tmp));
        lookup.add(new VarInsnNode(FLOAD, tmp));
        lookup.add(new InsnNode(FCONST_0));
        lookup.add(new InsnNode(FCMPL));
        lookup.add(new JumpInsnNode(IFLT, miss));
        lookup.add(new InsnNode(POP2));
        lookup.add(new VarInsnNode(FLOAD, tmp));
        lookup.add(new JumpInsnNode(GOTO, done));
        lookup.add(miss);
        lookup.add(new InsnNode(DUP2));
        m.instructions.insertBefore(width, lookup);
        InsnList save = new InsnList();
        save.add(new MethodInsnNode(INVOKESTATIC, CACHE, "save", "(Ljava/lang/Object;Ljava/lang/Object;F)F", false));
        save.add(done);
        m.instructions.insert(width, save);
        return true;
    }
}
