package com.atw.optimalzone.hook;

import com.atw.optimalzone.OptimalZoneMod;
import net.weavemc.api.Hook;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Lunar's Armor Status shows ArmorPlaces what it is about to read from a profile. */
public final class ArmorPlacesHook extends Hook implements Opcodes {
    static final String ARMOR = "com/moonsworth/lunar/client/ICCOCRICROHCHHOOOOHHRRRCRRIHOC/CCIRCHROCOHOCHICRORRCIRCRRIOHR/CIHOOIHOIROIIRCORCCHIOIIOCICCH/CCIRCHROCOHOCHICRORRCIRCRRIOHR";
    private static final String JSON = "(Lcom/google/gson/JsonObject;)V";

    public ArmorPlacesHook() { super(ARMOR); }

    @Override public void transform(ClassNode node, AssemblerConfig config) {
        if (!install(node)) OptimalZoneMod.log("Lunar's Armor Status is another one than expected, so its places stay as they are.");
    }

    /** Lunar's class only inherits how it reads. */
    static boolean install(ClassNode node) {
        boolean named = false;
        for (MethodNode method : node.methods) {
            if (method.name.equals("load") && method.desc.equals(JSON)) return false;
            for (AbstractInsnNode insn : method.instructions) if (insn instanceof LdcInsnNode text && "ARMORSTATUS".equals(text.cst)) named = true;
        }
        if (!named) return false;
        MethodNode load = new MethodNode(ACC_PUBLIC, "load", JSON, null, null);
        load.visitVarInsn(ALOAD, 1);
        load.visitMethodInsn(INVOKESTATIC, "com/atw/optimalzone/lunar/ArmorPlaces", "loading", JSON, false);
        load.visitVarInsn(ALOAD, 0);
        load.visitVarInsn(ALOAD, 1);
        load.visitMethodInsn(INVOKESPECIAL, node.superName, "load", JSON, false);
        load.visitInsn(RETURN);
        load.visitMaxs(2, 2);
        node.methods.add(load);
        return true;
    }
}
