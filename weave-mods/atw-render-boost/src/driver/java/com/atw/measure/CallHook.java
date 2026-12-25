package com.atw.measure;

import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Hears every call of OpenGL at LWJGL's own door. Only in a start with -Datw.measure.calls=true. */
public final class CallHook extends Hook implements Opcodes {
    private static final String OURS = "com/atw/measure/Calls";
    /** What only sets something. If it was so already, the call could have been left out. */
    private static final String STATE = "glEnable|glDisable|glEnableClientState|glDisableClientState|glBindTexture|glBlendFunc|glBlendFuncSeparate|glBlendFuncSeparateEXT|glAlphaFunc|glDepthFunc|glDepthMask"
            + "|glColorMask|glShadeModel|glMatrixMode|glColor[34]f|glActiveTexture(ARB)?|glClientActiveTexture(ARB)?|glTexEnv[if]|glTexParameter[if]|glFog[if]|glLineWidth|glCullFace|glPolygonOffset|glUseProgram"
            + "|glBindBuffer(ARB)?|glLogicOp|glMultiTexCoord2f(ARB)?|glNormal3f|glLightModeli|glColorMaterial";

    public CallHook() {
        super("org/lwjgl/opengl/GL11", "org/lwjgl/opengl/GL12", "org/lwjgl/opengl/GL13", "org/lwjgl/opengl/GL14", "org/lwjgl/opengl/GL15", "org/lwjgl/opengl/GL20", "org/lwjgl/opengl/GL30", "org/lwjgl/opengl/GL31",
                "org/lwjgl/opengl/GL32", "org/lwjgl/opengl/GL33", "org/lwjgl/opengl/ARBMultitexture", "org/lwjgl/opengl/ARBVertexBufferObject", "org/lwjgl/opengl/ARBBufferObject", "org/lwjgl/opengl/ARBShaderObjects",
                "org/lwjgl/opengl/ARBCopyBuffer", "org/lwjgl/opengl/ARBDrawInstanced", "org/lwjgl/opengl/ARBFramebufferObject", "org/lwjgl/opengl/EXTFramebufferObject", "org/lwjgl/opengl/EXTFramebufferBlit",
                "org/lwjgl/opengl/EXTBlendFuncSeparate", "org/lwjgl/opengl/EXTMultiDrawArrays");
    }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        if (!Boolean.getBoolean("atw.measure.calls")) return;
        for (MethodNode method : node.methods) {
            if ((method.access & ACC_STATIC) == 0 || (method.access & ACC_PUBLIC) == 0 || (method.access & ACC_NATIVE) != 0 || !method.name.matches("gl[A-Z].*")) continue;
            Type[] args = Type.getArgumentTypes(method.desc);
            boolean state = method.name.matches(STATE) && args.length <= 4;
            for (Type arg : args) if (arg.getSort() > Type.FLOAT) state = false;
            InsnList first = new InsnList();
            first.add(new LdcInsnNode(method.name));
            if (state) for (int i = 0; i < 4; i++) {
                if (i >= args.length) { first.add(new InsnNode(ICONST_0)); continue; }
                first.add(new VarInsnNode(args[i].getOpcode(ILOAD), i));
                if (args[i].getSort() == Type.FLOAT) first.add(new MethodInsnNode(INVOKESTATIC, "java/lang/Float", "floatToRawIntBits", "(F)I", false));
            }
            first.add(new MethodInsnNode(INVOKESTATIC, OURS, state ? "state" : "call", state ? "(Ljava/lang/String;IIII)V" : "(Ljava/lang/String;)V", false));
            method.instructions.insert(first);
            method.maxStack = Math.max(method.maxStack, 5);
        }
    }
}
