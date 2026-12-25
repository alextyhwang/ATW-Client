package com.atw.renderboost.hook;

import static com.atw.renderboost.hook.HookSupport.*;

import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** The wood of item frames from what is kept ({@link com.atw.renderboost.ground.FrameWood}), their maps ({@link com.atw.renderboost.ground.FrameMaps}) and round shadows ({@link com.atw.renderboost.ground.Shadows}) in one draw each. */
public final class StillHook extends Hook implements Opcodes {
    static final String FRAME = "net/minecraft/client/renderer/tileentity/RenderItemFrame";
    private static final String MODELS = "net/minecraft/client/renderer/BlockModelRenderer", MODEL = "Lnet/minecraft/client/resources/model/IBakedModel;";

    static final String RENDER = "net/minecraft/client/renderer/entity/Render", WORLD = "net/minecraft/client/renderer/RenderGlobal";
    static final String ALL_MAPS = "net/minecraft/client/gui/MapItemRenderer", MAP = ALL_MAPS + "$Instance";
    private static volatile boolean colored, forgotten;
    private static final String MAPS = "com/atw/renderboost/ground/FrameMaps", SHADOWS = "com/atw/renderboost/ground/Shadows", SHADOW = "(Lnet/minecraft/entity/Entity;DDDFF)V";

    public StillHook() { super(FRAME, RENDER, WORLD, MAP, ALL_MAPS); }

    /** We hear of new colors and of another world. Without both, maps stay with Minecraft. */
    public static boolean maps() { return colored && forgotten; }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        if (!change(node)) System.out.println("[ATW Render Boost] Left as it is: " + node.name + " is another one");
        else cfg.computeFrames();
    }

    static boolean change(ClassNode node) { return node.name.equals(FRAME) ? wood(node) : node.name.equals(RENDER) ? shadow(node) : node.name.equals(MAP) ? colors(node) : node.name.equals(ALL_MAPS) ? forget(node) : ends(node); }

    /** Nothing is gathered before RenderGlobal says that its entities begin, so a change in one class alone does no harm. */
    private static boolean shadow(ClassNode node) {
        boolean size = false;
        MethodNode draw = null;
        for (FieldNode field : node.fields) size |= field.name.equals("shadowSize") && field.desc.equals("F");
        for (MethodNode method : node.methods) if (named(method.name, "renderShadow") && method.desc.equals(SHADOW)) draw = method;
        if (!size || draw == null) return false;
        LabelNode theirs = new LabelNode();
        InsnList head = new InsnList();
        head.add(new VarInsnNode(ALOAD, 0));
        head.add(new VarInsnNode(ALOAD, 1));
        for (int i = 2; i < 8; i += 2) head.add(new VarInsnNode(DLOAD, i));
        head.add(new VarInsnNode(FLOAD, 8));
        head.add(new VarInsnNode(FLOAD, 9));
        head.add(new VarInsnNode(ALOAD, 0));
        head.add(new FieldInsnNode(GETFIELD, RENDER, "shadowSize", "F"));
        head.add(new MethodInsnNode(INVOKESTATIC, SHADOWS, "take", "(L" + RENDER + ";Lnet/minecraft/entity/Entity;DDDFFF)Z", false));
        head.add(new JumpInsnNode(IFEQ, theirs));
        head.add(new InsnNode(RETURN));
        head.add(theirs);
        draw.instructions.insert(head);
        return true;
    }

    /** Between Minecraft's own sections "entities" and "blockentities". Both words and all calls around them stay where they are: other hooks look for them. */
    private static boolean ends(ClassNode node) {
        AbstractInsnNode begin = null, end = null;
        MethodNode in = null;
        for (MethodNode method : node.methods) if (named(method.name, "renderEntities")) for (AbstractInsnNode insn : method.instructions.toArray()) {
            if (!(insn instanceof LdcInsnNode)) continue;
            Object word = ((LdcInsnNode) insn).cst;
            if (word.equals("entities")) { if (begin != null) return false; begin = section(insn); in = method; }
            if (word.equals("blockentities")) { if (end != null || in != method) return false; end = section(insn); }
        }
        if (begin == null || end == null) return false;
        in.instructions.insert(begin, new MethodInsnNode(INVOKESTATIC, SHADOWS, "open", "()V", false));
        in.instructions.insert(end, new MethodInsnNode(INVOKESTATIC, SHADOWS, "close", "()V", false));
        return true;
    }

    /** The call that takes the word. Lunar puts one of its own in between. */
    private static AbstractInsnNode section(AbstractInsnNode word) {
        AbstractInsnNode insn = word.getNext();
        for (int i = 0; insn != null && i < 40; i++, insn = insn.getNext()) {
            if (insn instanceof LdcInsnNode || insn instanceof JumpInsnNode) return null;
            if (insn instanceof MethodInsnNode && ((MethodInsnNode) insn).name.equals("endStartSection")) return insn;
        }
        return null;
    }

    /** Before the entity is made of what a frame holds. Without this place the maps stay with Minecraft. */
    private static void maps(ClassNode node) {
        for (MethodNode method : node.methods) if (named(method.name, "renderItem") && method.desc.equals("(Lnet/minecraft/entity/item/EntityItemFrame;)V"))
            for (AbstractInsnNode insn : method.instructions.toArray()) {
                if (insn.getOpcode() != NEW || !((TypeInsnNode) insn).desc.equals("net/minecraft/entity/item/EntityItem")) continue;
                LabelNode theirs = new LabelNode();
                InsnList ask = new InsnList();
                ask.add(new VarInsnNode(ALOAD, 1));
                ask.add(new VarInsnNode(ALOAD, 0));
                ask.add(new MethodInsnNode(INVOKEVIRTUAL, FRAME, "getRenderManager", "()Lnet/minecraft/client/renderer/entity/RenderManager;", false));
                ask.add(new MethodInsnNode(INVOKESTATIC, MAPS, "take", "(Lnet/minecraft/entity/item/EntityItemFrame;Lnet/minecraft/client/renderer/entity/RenderManager;)Z", false));
                ask.add(new JumpInsnNode(IFEQ, theirs));
                ask.add(new InsnNode(RETURN));
                ask.add(theirs);
                method.instructions.insertBefore(insn, ask);
                return;
            }
    }

    private static boolean forget(ClassNode node) {
        for (MethodNode method : node.methods) if (named(method.name, "clearLoadedMaps") && method.desc.equals("()V")) {
            method.instructions.insert(new MethodInsnNode(INVOKESTATIC, MAPS, "forget", "()V", false));
            forgotten = true;
            return true;
        }
        return false;
    }

    private static boolean colors(ClassNode node) {
        String map = "Lnet/minecraft/world/storage/MapData;";
        int fields = 0;
        for (FieldNode field : node.fields) if (field.name.equals("mapData") && field.desc.equals(map) || field.name.equals("mapTextureData") && field.desc.equals("[I")) fields++;
        MethodNode update = null;
        for (MethodNode method : node.methods) if (named(method.name, "updateMapTexture") && method.desc.equals("()V")) update = method;
        if (fields != 2 || update == null) return false;
        // Its beginning as well: a map is empty until its colors come.
        for (MethodNode method : node.methods) if (method == update || method.name.equals("<init>")) for (AbstractInsnNode insn : method.instructions.toArray()) if (insn.getOpcode() == RETURN) {
            InsnList tell = new InsnList();
            tell.add(new VarInsnNode(ALOAD, 0));
            tell.add(new FieldInsnNode(GETFIELD, MAP, "mapData", map));
            tell.add(new VarInsnNode(ALOAD, 0));
            tell.add(new FieldInsnNode(GETFIELD, MAP, "mapTextureData", "[I"));
            tell.add(new MethodInsnNode(INVOKESTATIC, MAPS, "changed", "(" + map + "[I)V", false));
            method.instructions.insertBefore(insn, tell);
        }
        colored = true;
        return true;
    }

    private static boolean wood(ClassNode node) {
        MethodInsnNode wood = null;
        for (MethodNode method : node.methods) if (named(method.name, "doRender")) for (AbstractInsnNode insn : method.instructions.toArray()) {
            if (insn.getOpcode() != INVOKEVIRTUAL) continue;
            MethodInsnNode call = (MethodInsnNode) insn;
            if (!call.owner.equals(MODELS) || !call.name.equals("renderModelBrightnessColor") || !call.desc.equals("(" + MODEL + "FFFF)V")) continue;
            if (wood != null) return false;
            wood = call;
        }
        if (wood == null) return false;
        maps(node);
        wood.setOpcode(INVOKESTATIC);
        wood.owner = "com/atw/renderboost/ground/FrameWood";
        wood.name = "draw";
        wood.desc = "(L" + MODELS + ";" + MODEL + "FFFF)V";
        return true;
    }
}
