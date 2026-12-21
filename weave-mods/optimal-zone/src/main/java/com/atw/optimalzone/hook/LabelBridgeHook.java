package com.atw.optimalzone.hook;

import com.atw.optimalzone.hook.FastLabelHook.Cursor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Reuse only the plain player component before Lunar publishes its mutable line list. */
final class LabelBridgeHook implements Opcodes {
    static final String ENTITY = "net/minecraft/entity/Entity";
    static final String LIVING = "net/minecraft/entity/EntityLivingBase";
    private static final String CACHE = "com/atw/optimalzone/render/LabelBridge";
    private static final String COMPONENT = "net/kyori/adventure/text/Component";
    private static final String BRIDGE = "bridge$getDisplayNameComponent";
    private static final String LUNAR = "com/moonsworth/lunar/";
    private static final String HOVER = "net/minecraft/event/HoverEvent";
    private static final String TAG = "net/minecraft/nbt/NBTTagCompound";
    private static final String TEXT = "net/minecraft/util/ChatComponentText";
    private static final String STRING = "()Ljava/lang/String;";

    static void mark(ClassNode node) {
        boolean entity = ENTITY.equals(node.name), living = LIVING.equals(node.name);
        MethodNode method = null;
        for (MethodNode m : node.methods) {
            boolean hover = m.name.endsWith("getHoverEvent") && m.desc.equals("()L" + HOVER + ";");
            boolean bridge = m.name.endsWith(BRIDGE) && m.desc.equals("()L" + COMPONENT + ";");
            if (!hover && !bridge) continue;
            // A descendant override invalidates only the bridge, independently of the root shortcut.
            if (!entity && !living) {
                add(node, "$Override");
                return;
            }
            if (method != null || entity != hover || (m.access & (ACC_STATIC | ACC_SYNCHRONIZED)) != 0
                    || !m.tryCatchBlocks.isEmpty()) return;
            method = m;
        }
        if (method == null) return;
        AbstractInsnNode first = method.instructions.getFirst();
        while (first != null && first.getOpcode() < 0) first = first.getNext();
        if (entity && method.name.equals("getHoverEvent") && plainHover(first)) add(node, "$Hover");
        if (living && ENTITY.equals(node.superName) && plainBridge(first)) add(node, "$Living");
    }

    private static void add(ClassNode node, String suffix) {
        if (!node.interfaces.contains(CACHE + suffix)) node.interfaces.add(CACHE + suffix);
    }

    private static boolean plainBridge(AbstractInsnNode first) {
        if (!(first instanceof VarInsnNode self) || self.getOpcode() != ALOAD || self.var != 0) return false;
        Cursor c = new Cursor(first);
        if (!c.call(INVOKEVIRTUAL, LIVING, "getDisplayName", "()Lnet/minecraft/util/IChatComponent;")
                || !c.load(ASTORE, 1)) return false;
        LabelRootHook.skipPadding(c);
        return c.load(ALOAD, 1) && c.take() instanceof TypeInsnNode cast && cast.getOpcode() == CHECKCAST
                && cast.desc.startsWith(LUNAR) && c.take() instanceof MethodInsnNode convert
                && convert.getOpcode() == INVOKESTATIC && convert.owner.startsWith(LUNAR)
                && convert.name.equals("asAdventure") && convert.desc.equals("(L" + cast.desc + ";)L" + COMPONENT + ";")
                && c.op(ARETURN) && c.take() == null;
    }

    // The complete hover payload is the UUID, optional entity type and unformatted player name.
    private static boolean plainHover(AbstractInsnNode first) {
        if (!(first instanceof TypeInsnNode tag) || tag.getOpcode() != NEW || !TAG.equals(tag.desc)) return false;
        Cursor c = new Cursor(first);
        return c.op(DUP) && c.call(INVOKESPECIAL, TAG, "<init>", "()V") && c.load(ASTORE, 1)
                && c.load(ALOAD, 0) && c.call(INVOKESTATIC, "net/minecraft/entity/EntityList", "getEntityString",
                "(L" + ENTITY + ";)Ljava/lang/String;") && c.load(ASTORE, 2)
                && key(c, "id") && c.load(ALOAD, 0) && c.call(INVOKEVIRTUAL, ENTITY, "getUniqueID", "()Ljava/util/UUID;")
                && c.call(INVOKEVIRTUAL, "java/util/UUID", "toString", STRING) && setString(c)
                && c.load(ALOAD, 2) && c.take() instanceof JumpInsnNode absent && absent.getOpcode() == IFNULL
                && key(c, "type") && c.load(ALOAD, 2) && setString(c)
                && new Cursor(absent.label).take() == new Cursor(c.current).take()
                && key(c, "name") && c.load(ALOAD, 0) && c.call(INVOKEVIRTUAL, ENTITY, "getName", STRING)
                && setString(c) && c.type(NEW, HOVER) && c.op(DUP) && c.take() instanceof FieldInsnNode action
                && action.getOpcode() == GETSTATIC && action.owner.equals(HOVER + "$Action")
                && action.name.equals("SHOW_ENTITY") && action.desc.equals("L" + HOVER + "$Action;")
                && c.type(NEW, TEXT) && c.op(DUP) && c.load(ALOAD, 1) && c.call(INVOKEVIRTUAL, TAG, "toString", STRING)
                && c.call(INVOKESPECIAL, TEXT, "<init>", "(Ljava/lang/String;)V")
                && c.call(INVOKESPECIAL, HOVER, "<init>", "(L" + HOVER + "$Action;Lnet/minecraft/util/IChatComponent;)V")
                && c.op(ARETURN) && c.take() == null;
    }

    private static boolean key(Cursor c, String name) {
        return c.load(ALOAD, 1) && c.take() instanceof LdcInsnNode key && name.equals(key.cst);
    }

    private static boolean setString(Cursor c) {
        return c.call(INVOKEVIRTUAL, TAG, "setString", "(Ljava/lang/String;Ljava/lang/String;)V");
    }

    static boolean install(MethodNode m) {
        if (!m.name.endsWith("renderName") || !m.desc.equals("(L" + LIVING + ";DDD)V")
                || (m.access & ACC_STATIC) != 0 || !m.tryCatchBlocks.isEmpty()) return false;
        MethodInsnNode site = null;
        for (AbstractInsnNode n : m.instructions) {
            if (!(n instanceof MethodInsnNode call)) continue;
            if (call.owner.equals(CACHE)) return false;
            if (!call.name.equals(BRIDGE)) continue;
            if (site != null || call.getOpcode() != INVOKEINTERFACE || !call.owner.startsWith(LUNAR)
                    || !call.desc.equals("()L" + COMPONENT + ";")
                    || !(call.getPrevious() instanceof TypeInsnNode cast) || cast.getOpcode() != CHECKCAST
                    || !cast.desc.equals(call.owner) || !(cast.getPrevious() instanceof VarInsnNode load)
                    || load.getOpcode() != ALOAD || load.var != 1
                    || !new Cursor(call).call(INVOKEINTERFACE, "java/util/List", "add", "(ILjava/lang/Object;)V"))
                return false;
            site = call;
        }
        if (site == null) return false;
        LabelNode miss = new LabelNode(), ready = new LabelNode();
        InsnList code = new InsnList();
        code.add(new InsnNode(DUP));
        code.add(new MethodInsnNode(INVOKESTATIC, CACHE, "lookup", "(Ljava/lang/Object;)Ljava/lang/Object;", false));
        code.add(new InsnNode(DUP));
        code.add(new JumpInsnNode(IFNULL, miss));
        code.add(new InsnNode(SWAP));
        code.add(new InsnNode(POP));
        code.add(new TypeInsnNode(CHECKCAST, COMPONENT));
        code.add(new JumpInsnNode(GOTO, ready));
        code.add(miss);
        code.add(new InsnNode(POP));
        code.add(new InsnNode(DUP));
        m.instructions.insertBefore(site, code);
        InsnList save = new InsnList();
        save.add(new InsnNode(DUP_X1));
        save.add(new MethodInsnNode(INVOKESTATIC, CACHE, "save", "(Ljava/lang/Object;Ljava/lang/Object;)V", false));
        save.add(ready);
        m.instructions.insert(site, save);
        return true;
    }
}
