package net.fabricmc.loader.atw;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Handle;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * Java builds a small class for every lambda when the code first gets there, about 20,000 of them until the main
 * menu, one after the other on the game's thread. In the class cache they can be ordinary classes instead, which
 * load ahead on other threads. Only plain lambdas and method references are written out, where a class of the same
 * package may do exactly what Java's would; everything else stays as it is.
 */
final class Lambdas implements Opcodes {
    private static final String FACTORY = "java/lang/invoke/LambdaMetafactory";
    /** Ends the name of a class made here, before its number. */
    static final String MARK = "_atwL";

    /** What another class may use of one. */
    private record About(int access, String parent, String[] interfaces, Map<String, Integer> methods) {}

    private final Map<String, byte[]> classes;
    private final ConcurrentMap<String, About> known = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, byte[]> made = new ConcurrentHashMap<>();
    private static final About NONE = new About(0, null, new String[0], Map.of());

    /** classes: by name with dots, as the class cache keeps them. */
    private Lambdas(Map<String, byte[]> classes) {
        this.classes = classes;
    }

    /** Writes out the lambdas of the named classes. Returns the classes that are new or other now; the given map stays. */
    static Map<String, byte[]> writeOut(Map<String, byte[]> classes, Collection<String> names) {
        Lambdas all = new Lambdas(classes);
        names.parallelStream().forEach(name -> {
            byte[] type = classes.get(name);
            if (type == null || name.startsWith("org.spongepowered.") || name.startsWith("com.llamalad7.")) return;
            try {
                all.one(name, type);
            } catch (RuntimeException unusual) {
                System.out.println("[ATW] Class cache: the lambdas of " + name + " stay, " + unusual);
            }
        });
        return all.made;
    }

    private void one(String name, byte[] bytes) {
        ClassNode c = new ClassNode();
        new ClassReader(bytes).accept(c, 0);
        if (!c.name.replace('/', '.').equals(name)) return;
        Map<String, byte[]> fresh = new HashMap<>();
        List<MethodNode> helpers = new ArrayList<>();
        for (MethodNode m : c.methods)
            for (AbstractInsnNode i : m.instructions.toArray()) {
                if (!(i instanceof InvokeDynamicInsnNode site) || !site.bsm.getOwner().equals(FACTORY) || !site.bsm.getName().equals("metafactory")) continue;
                String made = c.name + MARK + fresh.size();
                AbstractInsnNode instead = write(c, helpers, site, made, fresh);
                if (instead != null) m.instructions.set(site, instead);
            }
        if (fresh.isEmpty()) return;
        c.methods.addAll(helpers);
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        c.accept(writer);
        made.putAll(fresh);
        made.put(name, writer.toByteArray());
    }

    /** The class for one lambda, and the instruction that takes the place of Java's. Null when it is not a plain one. */
    private AbstractInsnNode write(ClassNode c, List<MethodNode> helpers, InvokeDynamicInsnNode site, String made, Map<String, byte[]> fresh) {
        Type[] held = Type.getArgumentTypes(site.desc);
        Type face = Type.getReturnType(site.desc), asked = (Type) site.bsmArgs[0], exact = (Type) site.bsmArgs[2];
        Handle target = (Handle) site.bsmArgs[1];
        Type[] given = asked.getArgumentTypes(), meant = exact.getArgumentTypes();
        if (target.getOwner().startsWith("[") || target.getOwner().startsWith("java/lang/invoke/") || !usable(c.name, face)) return null;

        // What the target takes, its object first.
        int tag = target.getTag();
        boolean makes = tag == H_NEWINVOKESPECIAL;
        List<Type> takes = new ArrayList<>();
        if (tag != H_INVOKESTATIC && !makes) takes.add(Type.getObjectType(target.getOwner()));
        takes.addAll(List.of(Type.getArgumentTypes(target.getDesc())));
        Type gives = makes ? Type.getObjectType(target.getOwner()) : Type.getReturnType(target.getDesc()), wanted = asked.getReturnType();
        if (takes.size() != held.length + given.length || given.length != meant.length) return null;
        for (int i = 0; i < held.length; i++) if (!fits(c.name, held[i], takes.get(i))) return null;
        for (int i = 0; i < given.length; i++) if (!fits(c.name, given[i], meant[i]) || !fits(c.name, meant[i], takes.get(held.length + i))) return null;
        if (wanted.getSort() != Type.VOID && !fits(c.name, gives, wanted)) return null;

        Call call = reach(c, helpers, target);
        if (call == null) return null;

        ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        w.visit(V1_8, ACC_FINAL | ACC_SUPER | ACC_SYNTHETIC, made, null, "java/lang/Object", new String[] {face.getInternalName()});
        String start = Type.getMethodDescriptor(Type.VOID_TYPE, held);
        for (int i = 0; i < held.length; i++) w.visitField(ACC_PRIVATE | ACC_FINAL, "a" + i, held[i].getDescriptor(), null, null);
        MethodVisitor m = w.visitMethod(ACC_PRIVATE, "<init>", start, null, null);
        m.visitCode();
        m.visitVarInsn(ALOAD, 0);
        m.visitMethodInsn(INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        for (int i = 0, at = 1; i < held.length; at += held[i++].getSize()) {
            m.visitVarInsn(ALOAD, 0);
            m.visitVarInsn(held[i].getOpcode(ILOAD), at);
            m.visitFieldInsn(PUTFIELD, made, "a" + i, held[i].getDescriptor());
        }
        end(m, RETURN);

        // Java makes a lambda that holds nothing once, when the code first gets there. So does this.
        boolean single = held.length == 0;
        if (single) w.visitField(ACC_STATIC | ACC_FINAL, "it", face.getDescriptor(), null, null);
        m = w.visitMethod(ACC_STATIC, single ? "<clinit>" : "of", single ? "()V" : site.desc, null, null);
        m.visitCode();
        m.visitTypeInsn(NEW, made);
        m.visitInsn(DUP);
        for (int i = 0, at = 0; i < held.length; at += held[i++].getSize()) m.visitVarInsn(held[i].getOpcode(ILOAD), at);
        m.visitMethodInsn(INVOKESPECIAL, made, "<init>", start, false);
        if (single) m.visitFieldInsn(PUTSTATIC, made, "it", face.getDescriptor());
        end(m, single ? RETURN : ARETURN);

        m = w.visitMethod(ACC_PUBLIC, site.name, asked.getDescriptor(), null, null);
        m.visitCode();
        if (call.makes) {
            m.visitTypeInsn(NEW, call.owner);
            m.visitInsn(DUP);
        }
        for (int i = 0; i < held.length; i++) {
            m.visitVarInsn(ALOAD, 0);
            m.visitFieldInsn(GETFIELD, made, "a" + i, held[i].getDescriptor());
            turn(m, held[i], takes.get(i));
        }
        for (int i = 0, at = 1; i < given.length; at += given[i++].getSize()) {
            m.visitVarInsn(given[i].getOpcode(ILOAD), at);
            turn(m, given[i], meant[i]);
            turn(m, meant[i], takes.get(held.length + i));
        }
        m.visitMethodInsn(call.opcode, call.owner, call.name, call.desc, call.face);
        if (wanted.getSort() == Type.VOID) {
            if (gives.getSize() > 0) m.visitInsn(gives.getSize() == 2 ? POP2 : POP);
        } else {
            turn(m, gives, wanted);
        }
        end(m, wanted.getOpcode(IRETURN));
        w.visitEnd();
        fresh.put(made.replace('/', '.'), w.toByteArray());
        return single ? new FieldInsnNode(GETSTATIC, made, "it", face.getDescriptor()) : new MethodInsnNode(INVOKESTATIC, made, "of", site.desc, false);
    }

    private static void end(MethodVisitor m, int opcode) {
        m.visitInsn(opcode);
        m.visitMaxs(0, 0);
        m.visitEnd();
    }

    // ---- calling the target from a class of the same package

    private record Call(int opcode, String owner, String name, String desc, boolean face, boolean makes) {}

    private Call reach(ClassNode c, List<MethodNode> helpers, Handle h) {
        boolean makes = h.getTag() == H_NEWINVOKESPECIAL;
        int opcode = switch (h.getTag()) {
            case H_INVOKESTATIC -> INVOKESTATIC;
            case H_INVOKEVIRTUAL -> INVOKEVIRTUAL;
            case H_INVOKEINTERFACE -> INVOKEINTERFACE;
            default -> INVOKESPECIAL;
        };
        Call plain = new Call(opcode, h.getOwner(), h.getName(), h.getDesc(), h.isInterface(), makes);
        MethodNode own = null;
        if (h.getOwner().equals(c.name)) for (MethodNode m : c.methods) if (m.name.equals(h.getName()) && m.desc.equals(h.getDesc())) own = m;
        if (own == null || (own.access & ACC_PRIVATE) == 0) {
            // Calling a method of its own past those that replace it is for the class itself.
            if (h.getTag() == H_INVOKESPECIAL) return null;
            return own != null || reachable(c.name, h) ? plain : null;
        }
        boolean face = (c.access & ACC_INTERFACE) != 0;
        if (h.getTag() == H_INVOKESTATIC) {
            // A static method cannot replace another one, so opening it changes nothing for anybody else.
            own.access = own.access & ~ACC_PRIVATE | (face ? ACC_PUBLIC : 0);
            return plain;
        }
        // A private one stays private; a small static method beside it passes the call on.
        Type back = makes ? Type.getObjectType(c.name) : Type.getReturnType(h.getDesc());
        List<Type> takes = new ArrayList<>();
        if (!makes) takes.add(Type.getObjectType(c.name));
        takes.addAll(List.of(Type.getArgumentTypes(h.getDesc())));
        MethodNode m = new MethodNode(ACC_STATIC | ACC_SYNTHETIC | (face ? ACC_PUBLIC : 0), "atw$" + helpers.size() + "$" + (makes ? "new" : h.getName().replace('<', '_').replace('>', '_')),
            Type.getMethodDescriptor(back, takes.toArray(new Type[0])), null, null);
        if (makes) {
            m.visitTypeInsn(NEW, c.name);
            m.visitInsn(DUP);
        }
        int at = 0;
        for (Type type : takes) {
            m.visitVarInsn(type.getOpcode(ILOAD), at);
            at += type.getSize();
        }
        m.visitMethodInsn(INVOKESPECIAL, c.name, h.getName(), h.getDesc(), face);
        m.visitInsn(back.getOpcode(IRETURN));
        helpers.add(m);
        return new Call(INVOKESTATIC, c.name, m.name, m.desc, face, false);
    }

    /** Whether the class from may call it: public, or not private in the same package. */
    private boolean reachable(String from, Handle h) {
        if (!usable(from, Type.getObjectType(h.getOwner()))) return false;
        String wanted = h.getName() + h.getDesc();
        if (!classes.containsKey(h.getOwner().replace('/', '.'))) return ofJava(h.getOwner(), h.getName(), h.getDesc());
        for (String type = h.getOwner(); type != null;) {
            About about = about(type);
            if (about == NONE) return h.getTag() != H_NEWINVOKESPECIAL && ofJava(type, h.getName(), h.getDesc());
            Integer access = about.methods.get(wanted);
            if (access != null) return (access & ACC_PUBLIC) != 0 || (access & ACC_PRIVATE) == 0 && samePackage(from, type) && samePackage(from, h.getOwner());
            // An interface's own methods are public. Its parents are not worth the search.
            if (h.getTag() == H_NEWINVOKESPECIAL || h.getTag() == H_INVOKESTATIC) return false;
            if (h.isInterface()) return true;
            type = about.parent;
        }
        return false;
    }

    /** Whether a class of the package of from may name this type. */
    private boolean usable(String from, Type type) {
        while (type.getSort() == Type.ARRAY) type = type.getElementType();
        if (type.getSort() != Type.OBJECT) return true;
        String name = type.getInternalName();
        About about = about(name);
        if (about != NONE) return (about.access & ACC_PUBLIC) != 0 || samePackage(from, name);
        Class<?> found = java(name);
        return found != null && Modifier.isPublic(found.getModifiers()) && found.getModule().isExported(found.getPackageName());
    }

    private static boolean samePackage(String a, String b) {
        return a.substring(0, a.lastIndexOf('/') + 1).equals(b.substring(0, b.lastIndexOf('/') + 1));
    }

    private About about(String name) {
        return known.computeIfAbsent(name, key -> {
            byte[] type = classes.get(key.replace('/', '.'));
            if (type == null) return NONE;
            ClassNode c = new ClassNode();
            new ClassReader(type).accept(c, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            Map<String, Integer> methods = new HashMap<>();
            for (MethodNode m : c.methods) methods.put(m.name + m.desc, m.access);
            return new About(c.access, c.superName, c.interfaces.toArray(new String[0]), methods);
        });
    }

    /** One of Java's own classes. Others that are not in the cache are unknown, and their lambdas stay. */
    private static Class<?> java(String name) {
        if (!name.startsWith("java/")) return null;
        try {
            return Class.forName(name.replace('/', '.'), false, ClassLoader.getPlatformClassLoader());
        } catch (ClassNotFoundException | LinkageError none) {
            return null;
        }
    }

    private static boolean ofJava(String owner, String name, String desc) {
        Class<?> type = java(owner);
        if (type == null || !Modifier.isPublic(type.getModifiers()) || !type.getModule().isExported(type.getPackageName())) return false;
        if (name.equals("<init>")) {
            for (Constructor<?> each : type.getConstructors()) if (Type.getConstructorDescriptor(each).equals(desc)) return true;
            return false;
        }
        for (Method each : type.getMethods()) if (each.getName().equals(name) && Type.getMethodDescriptor(each).equals(desc)) return true;
        return false;
    }

    // ---- values

    private static final Map<Integer, String> BOXES = Map.of(Type.BOOLEAN, "java/lang/Boolean", Type.CHAR, "java/lang/Character", Type.BYTE, "java/lang/Byte", Type.SHORT, "java/lang/Short",
        Type.INT, "java/lang/Integer", Type.FLOAT, "java/lang/Float", Type.LONG, "java/lang/Long", Type.DOUBLE, "java/lang/Double");

    private static boolean simple(Type type) {
        return type.getSort() < Type.ARRAY;
    }

    /** Whether turn() can make one of the other: the same, a cast, or a number and its own box. */
    private boolean fits(String from, Type have, Type need) {
        if (have.equals(need)) return true;
        if (have.getSort() == Type.VOID || need.getSort() == Type.VOID) return false;
        if (simple(have)) return !simple(need) && need.getSort() == Type.OBJECT && (need.getInternalName().equals(BOXES.get(have.getSort())) || need.getInternalName().equals("java/lang/Object"));
        if (simple(need)) return have.getSort() == Type.OBJECT && have.getInternalName().equals(BOXES.get(need.getSort()));
        return usable(from, need);
    }

    private static void turn(MethodVisitor m, Type have, Type need) {
        if (have.equals(need)) return;
        if (simple(have)) {
            String box = BOXES.get(have.getSort());
            m.visitMethodInsn(INVOKESTATIC, box, "valueOf", "(" + have.getDescriptor() + ")L" + box + ";", false);
        } else if (simple(need)) {
            m.visitMethodInsn(INVOKEVIRTUAL, have.getInternalName(), need.getClassName() + "Value", "()" + need.getDescriptor(), false);
        } else if (!need.getInternalName().equals("java/lang/Object")) {
            m.visitTypeInsn(CHECKCAST, need.getInternalName());
        }
    }
}
