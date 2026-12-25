package com.atw.renderboost.hook;

import java.util.ArrayList;
import java.util.List;
import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Hands what the block texture's moving pictures send in a tick to Animations. Those of shaders and of single pictures, which other loops of the same method send, go out as before. */
public final class AnimationHook extends Hook implements Opcodes {
    static final String MAP = "net/minecraft/client/renderer/texture/TextureMap", SPRITE = "net/minecraft/client/renderer/texture/TextureAtlasSprite",
            COMPASS = "net/minecraft/client/renderer/texture/TextureCompass", CLOCK = "net/minecraft/client/renderer/texture/TextureClock";
    private static final String UTIL = "net/minecraft/client/renderer/texture/TextureUtil", UPLOAD = "([[IIIIIZZ)V", OURS = "com/atw/renderboost/Animations", HOLES = "com/atw/renderboost/ground/Holes";

    public AnimationHook() { super(MAP, SPRITE, COMPASS, CLOCK); }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        if (!(node.name.equals(MAP) ? map(node) : node.name.equals(SPRITE) ? sprite(node) : hand(node))) System.out.println("[ATW Render Boost] Moving pictures are sent as before: another " + node.name.substring(node.name.lastIndexOf('/') + 1));
    }

    /** Around the first call for a picture, which stands in the loop for the texture itself. */
    static boolean map(ClassNode node) {
        if (node.methods.stream().noneMatch(method -> method.name.equals("getGlTextureId") && method.desc.equals("()I"))
                && !"net/minecraft/client/renderer/texture/AbstractTexture".equals(node.superName)) return false;
        List<MethodNode> made = new ArrayList<MethodNode>();
        for (MethodNode method : node.methods) if (NameParseHookStage.logicalName(method.name).equals("loadTextureAtlas")) made.add(method);
        if (made.isEmpty()) return false;
        for (MethodNode method : node.methods) {
            if (!method.name.equals("updateAnimations") || !method.desc.equals("()V")) continue;
            MethodInsnNode bind = null, picture = null;
            for (AbstractInsnNode insn : method.instructions) {
                if (!(insn instanceof MethodInsnNode)) continue;
                MethodInsnNode call = (MethodInsnNode) insn;
                if (bind == null && call.owner.equals(UTIL) && call.name.equals("bindTexture") && call.desc.equals("(I)V")) bind = call;
                if (picture == null && call.owner.equals(SPRITE) && call.name.equals("updateAnimation") && call.desc.equals("()V")) picture = call;
            }
            if (bind == null || picture == null || method.instructions.indexOf(bind) > method.instructions.indexOf(picture)) return false;
            // The number of the texture lies on the stack, once for Minecraft and once for us.
            InsnList open = new InsnList();
            open.add(new InsnNode(DUP));
            open.add(new MethodInsnNode(INVOKESTATIC, OURS, "open", "(I)V", false));
            method.instructions.insertBefore(bind, open);
            method.maxStack++;
            // The first question after the loop is whether pictures have textures of their own. Whatever comes from there on is not ours.
            AbstractInsnNode after = null;
            for (AbstractInsnNode insn = picture.getNext(); insn != null && after == null; insn = insn.getNext())
                if (insn instanceof MethodInsnNode && ((MethodInsnNode) insn).name.equals("isMultiTexture")) after = insn;
            if (after == null) for (AbstractInsnNode insn = method.instructions.getLast(); insn != null && after == null; insn = insn.getPrevious()) if (insn.getOpcode() == RETURN) after = insn;
            method.instructions.insertBefore(after, new MethodInsnNode(INVOKESTATIC, OURS, "close", "()V", false));
            for (MethodNode anew : made) {
                anew.instructions.insert(new MethodInsnNode(INVOKESTATIC, OURS, "forget", "()V", false));
                anew.instructions.insert(new MethodInsnNode(INVOKESTATIC, HOLES, "forget", "()V", false));
            }
            return true;
        }
        return false;
    }

    static boolean sprite(ClassNode node) {
        for (MethodNode method : node.methods) if (NameParseHookStage.logicalName(method.name).equals("clearFramesTextureData") && method.desc.equals("()V")) {
            InsnList learn = new InsnList();
            learn.add(new VarInsnNode(ALOAD, 0));
            learn.add(new MethodInsnNode(INVOKESTATIC, HOLES, "learn", "(L" + SPRITE + ";)V", false));
            method.instructions.insert(learn);
        }
        List<MethodInsnNode> found = new ArrayList<MethodInsnNode>();
        for (MethodNode method : node.methods) if (method.name.startsWith("updateAnimation") && method.desc.equals("()V")) for (AbstractInsnNode insn : method.instructions)
            if (insn instanceof MethodInsnNode && ((MethodInsnNode) insn).owner.equals(UTIL) && ((MethodInsnNode) insn).name.equals("uploadTextureMipmap") && ((MethodInsnNode) insn).desc.equals(UPLOAD)) found.add((MethodInsnNode) insn);
        if (found.isEmpty() || found.size() > 2) return false;
        for (MethodInsnNode call : found) { call.owner = OURS; call.name = "upload"; }
        return true;
    }

    /** The two send their pictures themselves. Outside of the texture's own loop, as for a compass in an item frame, Animations sends them at once. */
    static boolean hand(ClassNode node) {
        MethodInsnNode found = null;
        for (MethodNode method : node.methods) for (AbstractInsnNode insn : method.instructions) if (insn instanceof MethodInsnNode && ((MethodInsnNode) insn).owner.equals(UTIL)
                && ((MethodInsnNode) insn).name.equals("uploadTextureMipmap") && ((MethodInsnNode) insn).desc.equals(UPLOAD)) {
            if (found != null) return false;
            found = (MethodInsnNode) insn;
        }
        if (found == null) return false;
        found.owner = OURS;
        found.name = "upload";
        return true;
    }
}
