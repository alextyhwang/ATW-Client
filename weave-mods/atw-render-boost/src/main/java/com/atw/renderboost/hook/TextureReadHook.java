package com.atw.renderboost.hook;

import net.weavemc.api.Hook;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

/** Replace only the pixel conversion, leaving allocation, uploads and their ordering intact. */
public final class TextureReadHook extends Hook {
    static final String UPLOAD = "net/minecraft/client/renderer/texture/TextureUtil";
    static final String DYNAMIC = "net/minecraft/client/renderer/texture/DynamicTexture";

    public TextureReadHook() { super(UPLOAD, DYNAMIC); }

    @Override public void transform(ClassNode node, AssemblerConfig config) {
        // Plain work of the processor, whatever draws: OptiFine's sky pictures and Lunar's letters go through here at the start.
        if ("0".equals(System.getenv("ATW_FAST_TEXTURE_READ"))) return;
        for (MethodNode method : node.methods) patch(node.name, method);
    }

    static boolean patch(String owner, MethodNode method) {
        boolean upload = UPLOAD.equals(owner) && "uploadTextureImageSubImpl".equals(method.name)
                && "(Ljava/awt/image/BufferedImage;IIZZ)V".equals(method.desc);
        boolean dynamic = DYNAMIC.equals(owner) && "<init>".equals(method.name)
                && "(Ljava/awt/image/BufferedImage;)V".equals(method.desc);
        if (!upload && !dynamic) return false;
        MethodInsnNode read = null;
        for (AbstractInsnNode n : method.instructions) {
            if (n.getOpcode() != Opcodes.INVOKEVIRTUAL) continue;
            MethodInsnNode call = (MethodInsnNode)n;
            if ("java/awt/image/BufferedImage".equals(call.owner) && "getRGB".equals(call.name)
                    && "(IIII[III)[I".equals(call.desc)) {
                if (read != null) return false;
                read = call;
            }
        }
        if (read == null) return false;
        // Identical stack effect. The old receiver is the first static argument.
        method.instructions.set(read, new MethodInsnNode(Opcodes.INVOKESTATIC,
                "com/atw/renderboost/hook/TexturePixels", "read", "(Ljava/awt/image/BufferedImage;IIII[III)[I", false));
        return true;
    }
}
