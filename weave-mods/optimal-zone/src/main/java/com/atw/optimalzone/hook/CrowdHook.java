package com.atw.optimalzone.hook;

import com.atw.optimalzone.render.RenderOptions;
import net.weavemc.api.Hook;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Leads living things and their names into our buffers. A method that looks unknown stays as it is, and then nothing here runs. */
public final class CrowdHook extends Hook implements Opcodes {
    private static final String R = "net/minecraft/client/renderer/", E = R + "entity/", CROWD = "com/atw/optimalzone/crowd/", NAMES = CROWD + "Names", BODIES = CROWD + "Bodies", M = "net/minecraft/client/model/", ENTITY = "Lnet/minecraft/entity/Entity;";

    public CrowdHook() { super(R + "RenderGlobal", E + "Render", E + "RendererLivingEntity", R + "Tessellator", "net/minecraft/client/gui/FontRenderer",
            E + "RenderManager", R + "GlStateManager", R + "texture/TextureUtil", M + "ModelBiped", M + "ModelPlayer", M + "ModelArmorStand", M + "ModelSkeletonHead", M + "ModelHumanoidHead"); }

    @Override public void transform(ClassNode node, AssemblerConfig config) {
        if (!RenderOptions.CROWD) return;
        boolean done = false;
        for (MethodNode m : node.methods) done |= install(node.name, m);
        if (done) config.computeFrames();
        if (!done) System.out.println("[ATW Overlay] No place for crowds in " + node.name);
    }

    static boolean install(String owner, MethodNode m) {
        switch (owner.substring(owner.lastIndexOf('/') + 1)) {
            case "RenderGlobal": return m.name.equals("renderEntities") && m.desc.endsWith("F)V") && around(m);
            case "Render": return m.name.equals("doRender") && m.desc.equals("(" + ENTITY + "DDDFF)V") && name(m);
            case "RendererLivingEntity": if (!m.name.endsWith("impl$setupLabelTransform") || !m.desc.equals("(DDD)V")) return false;
                InsnList place = new InsnList();
                for (int i = 1; i < 6; i += 2) place.add(new VarInsnNode(DLOAD, i));
                place.add(new MethodInsnNode(INVOKESTATIC, NAMES, "place", "(DDD)V", false));
                m.instructions.insert(place);
                return true;
            case "Tessellator": if (!m.name.equals("draw") || !m.desc.equals("()V")) return false;
                for (String who : new String[]{NAMES, BODIES}) {
                    InsnList quads = new InsnList();
                    quads.add(new VarInsnNode(ALOAD, 0));
                    quads.add(new FieldInsnNode(GETFIELD, owner, "worldRenderer", "L" + R + "WorldRenderer;"));
                    quads.add(new MethodInsnNode(INVOKESTATIC, who, "drawn", "(L" + R + "WorldRenderer;)V", false));
                    early(m, who, quads);
                }
                return true;
            case "FontRenderer": if (!m.name.endsWith("renderStringAtPos") || !m.desc.equals("(Ljava/lang/String;ZI)V") || (m.access & ACC_STATIC) != 0) return false;
                InsnList text = new InsnList();
                text.add(new VarInsnNode(ALOAD, 0));
                text.add(new VarInsnNode(ALOAD, 1));
                text.add(new VarInsnNode(ILOAD, 2));
                text.add(new MethodInsnNode(INVOKESTATIC, NAMES, "text", "(Ljava/lang/Object;Ljava/lang/String;Z)V", false));
                return early(m, NAMES, text);
            case "RenderManager": return m.name.equals("doRenderEntity") && m.desc.equals("(" + ENTITY + "DDDFFZ)Z") && entity(m);
            case "GlStateManager": if (!m.name.equals("deleteTexture") || !m.desc.equals("(I)V")) return false;
                m.instructions.insert(new MethodInsnNode(INVOKESTATIC, CROWD + "Game", "gone", "(I)V", false));
                m.instructions.insert(new VarInsnNode(ILOAD, 0));
                return true;
            case "TextureUtil":
                boolean image = m.name.equals("uploadTextureImageAllocate") && m.desc.equals("(ILjava/awt/image/BufferedImage;ZZ)I");
                if (!image && !(m.name.equals("uploadTexture") && m.desc.equals("(I[III)V"))) return false;
                InsnList sent = new InsnList();
                sent.add(new VarInsnNode(ILOAD, 0));
                sent.add(new VarInsnNode(ALOAD, 1));
                if (!image) { sent.add(new VarInsnNode(ILOAD, 2)); sent.add(new VarInsnNode(ILOAD, 3)); }
                sent.add(new MethodInsnNode(INVOKESTATIC, CROWD + "Covers", "sent", image ? "(ILjava/awt/image/BufferedImage;)V" : "(I[III)V", false));
                m.instructions.insert(sent);
                return true;
            case "ModelBiped": case "ModelPlayer": case "ModelArmorStand": case "ModelSkeletonHead": case "ModelHumanoidHead": if (!m.name.equals("render") || !m.desc.equals("(" + ENTITY + "FFFFFF)V")) return false;
                InsnList model = new InsnList();
                model.add(new VarInsnNode(ALOAD, 0));
                model.add(new VarInsnNode(ALOAD, 1));
                for (int i = 2; i < 8; i++) model.add(new VarInsnNode(FLOAD, i));
                model.add(new MethodInsnNode(INVOKESTATIC, BODIES, owner.endsWith("Head") ? "skull" : "model", "(L" + M + "ModelBase;" + ENTITY + "FFFFFF)V", false));
                return early(m, BODIES, model);
            default: return false;
        }
    }

    /** While somebody or a name is written down: this, and nothing else of the method. */
    private static boolean early(MethodNode m, String who, InsnList instead) {
        LabelNode usual = new LabelNode();
        InsnList code = new InsnList();
        code.add(new MethodInsnNode(INVOKESTATIC, who, "writing", "()Z", false));
        code.add(new JumpInsnNode(IFEQ, usual));
        code.add(instead);
        code.add(new InsnNode(RETURN));
        code.add(usual);
        m.instructions.insert(code);
        return true;
    }

    private static boolean name(MethodNode m) {
        MethodInsnNode only = null;
        for (AbstractInsnNode n : m.instructions) if (n instanceof MethodInsnNode call && call.name.equals("renderName") && call.desc.equals("(" + ENTITY + "DDD)V")) {
            if (only != null) return false;
            only = call;
        }
        if (only == null || only.getOpcode() != INVOKEVIRTUAL) return false;
        m.instructions.set(only, new MethodInsnNode(INVOKESTATIC, NAMES, "draw", "(L" + E + "Render;" + ENTITY + "DDD)V", false));
        return true;
    }

    private static boolean entity(MethodNode m) {
        MethodInsnNode only = null;
        for (AbstractInsnNode n : m.instructions) if (n instanceof MethodInsnNode call && call.name.equals("doRender") && call.desc.equals("(" + ENTITY + "DDDFF)V") && call.owner.equals(E + "Render")) {
            if (only != null) return false;
            only = call;
        }
        if (only == null || only.getOpcode() != INVOKEVIRTUAL) return false;
        m.instructions.set(only, new MethodInsnNode(INVOKESTATIC, BODIES, "draw", "(L" + E + "Render;" + ENTITY + "DDDFF)V", false));
        return true;
    }

    /** Between OptiFine's setup for entities and the first tile entity. */
    private static boolean around(MethodNode m) {
        MethodInsnNode begin = null, end = null;
        boolean blocks = false;
        for (AbstractInsnNode n : m.instructions) {
            if (n instanceof LdcInsnNode text && "blockentities".equals(text.cst)) blocks = true;
            if (!(n instanceof MethodInsnNode call)) continue;
            if (call.name.equals("updateItemRenderDistance") && call.owner.endsWith("RenderItemFrame")) { if (begin != null) return false; begin = call; }
            if (blocks && end == null && call.name.equals("enableStandardItemLighting")) end = call;
        }
        if (begin == null || end == null) return false;
        m.instructions.insert(begin, new MethodInsnNode(INVOKESTATIC, CROWD + "Game", "begin", "()V", false));
        m.instructions.insert(end, new MethodInsnNode(INVOKESTATIC, CROWD + "Game", "end", "()V", false));
        return true;
    }
}
