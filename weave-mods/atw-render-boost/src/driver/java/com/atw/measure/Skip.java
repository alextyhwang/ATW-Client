package com.atw.measure;

import java.util.HashMap;
import java.util.Map;
import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/**
 * Parts of a frame or a tick left out altogether, to see what the best change to one of them could bring at most, before anybody works on it: flip NAME SECONDS com.atw.measure.Skip PART.
 * Nothing of this is for playing.
 */
public final class Skip {
    public static boolean chat, particles, particleTicks, sky, clouds, hand, randomBlocks, pictures, lightMap, list, hearts, sidebar;

    private Skip() {}

    public static final class Hooks extends Hook implements Opcodes {
        private static final String[][] PARTS = {
            {"net/minecraft/client/gui/GuiNewChat", "drawChat", "chat"}, {"net/minecraft/client/particle/EffectRenderer", "renderParticles", "particles"},
            {"net/minecraft/client/particle/EffectRenderer", "updateEffects", "particleTicks"}, {"net/minecraft/client/renderer/RenderGlobal", "renderSky", "sky"},
            {"net/minecraft/client/renderer/RenderGlobal", "renderClouds", "clouds"}, {"net/minecraft/client/renderer/ItemRenderer", "renderItemInFirstPerson", "hand"},
            {"net/minecraft/client/multiplayer/WorldClient", "doVoidFogParticles", "randomBlocks"}, {"net/minecraft/client/renderer/texture/TextureMap", "updateAnimations", "pictures"},
            {"net/minecraft/client/renderer/EntityRenderer", "updateLightmap", "lightMap"}, {"net/minecraft/client/gui/GuiPlayerTabOverlay", "renderPlayerlist", "list"},
            {"net/minecraft/client/gui/GuiIngame", "renderPlayerStats", "hearts"}, {"net/minecraft/client/gui/GuiIngame", "renderScoreboard", "sidebar"}};
        private static final Map<String, Integer> NAMES = new HashMap<String, Integer>();
        static { for (String[] part : PARTS) NAMES.put(part[0], 0); }

        public Hooks() { super(NAMES.keySet().toArray(new String[0])); }

        @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
            if (!Boolean.getBoolean("atw.measure.skip")) return;
            for (String[] part : PARTS) {
                if (!node.name.equals(part[0])) continue;
                int found = 0;
                for (MethodNode method : node.methods) {
                    if (!method.name.equals(part[1]) || !method.desc.endsWith(")V")) continue;
                    LabelNode go = new LabelNode();
                    InsnList first = new InsnList();
                    first.add(new FieldInsnNode(GETSTATIC, "com/atw/measure/Skip", part[2], "Z"));
                    first.add(new JumpInsnNode(IFEQ, go));
                    first.add(new InsnNode(RETURN));
                    first.add(go);
                    method.instructions.insert(first);
                    method.maxStack = Math.max(method.maxStack, 1);
                    found++;
                }
                System.out.println("[ATWMEASURE] SKIP " + part[2] + " " + found);
                cfg.computeFrames();
            }
        }
    }
}
