package com.atw.measure;

import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Names for the parts of a frame that OptiFine draws for a shader pack and Minecraft's pie chart does not know. Its shadow pass has names of its own. */
public final class PassHook extends Hook {
    private static final String[][] PARTS = {{"clearRenderBuffer", "pack: clear"}, {"beginSky", "pack: sky"}, {"beginEntities", "pack: entities"}, {"beginBlockEntities", "pack: block entities"},
        {"beginWater", "pack: water"}, {"genCompositeMipmap", "pack: mipmaps"}, {"renderDeferred", "deferred"}, {"renderCompositeFinal", "composite"}, {"renderFinal", "final"}, {"endRender", "pack: end"}};

    public PassHook() { super("net/optifine/shaders/Shaders"); }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        for (MethodNode method : node.methods) {
            if (method.desc.equals("()V")) for (String[] part : PARTS) if (method.name.equals(part[0])) mark(method, "pass", part[1]);
            if (method.name.equals("drawComposite")) mark(method, "quad", "");
        }
    }

    private static void mark(MethodNode method, String how, String name) {
        InsnList first = new InsnList();
        first.add(new LdcInsnNode(name));
        first.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "com/atw/measure/PassHook", how, "(Ljava/lang/String;)V", false));
        method.instructions.insert(first);
    }

    private static String row = "";
    private static int number;
    private static final String[][] NAMES = {new String[40], new String[40]};

    public static void pass(String name) {
        if (name.equals("deferred") || name.equals("composite")) { row = name; number = 0; }
        Sampler.section(name);
    }

    /** One of a pack's passes over the whole picture. */
    public static void quad(String none) {
        String[] names = NAMES[row.equals("deferred") ? 0 : 1];
        int at = Math.min(number++, names.length - 1);
        if (names[at] == null) names[at] = row + " " + at;
        Sampler.section(names[at]);
    }
}
