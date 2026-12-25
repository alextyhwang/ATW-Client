import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/**
 * Hooks MOD.jar GAME.jar [LIBRARY.jar...]: whether every place our mixins reach for is there in this version of the game. A place that is missing compiles, and only ends or
 * breaks a game when the class is loaded, which can be as late as the first world. Names each one that is missing and ends with 1. Slices are not looked at.
 */
public final class Hooks {
    private static final String INJECTION = "Lorg/spongepowered/asm/mixin/injection/", GEN = "Lorg/spongepowered/asm/mixin/gen/";
    private static final Map<String, ClassNode> known = new HashMap<>();
    private static final List<ZipFile> jars = new ArrayList<>();
    private static final List<String> missing = new ArrayList<>();

    public static void main(String[] args) throws Exception {
        for (int i = 0; i < args.length; i++) if (Files.exists(Path.of(args[i]))) jars.add(new ZipFile(args[i]));
        int looked = 0;
        try (ZipFile mod = new ZipFile(args[0])) {
            for (ZipEntry entry : Collections.list(mod.entries())) {
                if (!entry.getName().matches("com/atw/modern/mixin/[^/$]+\\.class")) continue;
                ClassNode mixin = new ClassNode();
                new ClassReader(mod.getInputStream(entry).readAllBytes()).accept(mixin, 0);
                looked += mixin(mixin);
            }
        }
        for (String one : missing) System.err.println("missing: " + one);
        if (looked < 50) missing.add("only " + looked + " hooks were found at all");
        System.out.println(looked + " hooks, " + missing.size() + " missing");
        System.exit(missing.isEmpty() ? 0 : 1);
    }

    private static int mixin(ClassNode mixin) throws Exception {
        String name = mixin.name.substring(mixin.name.lastIndexOf('/') + 1);
        AnnotationNode about = find(both(mixin.visibleAnnotations, mixin.invisibleAnnotations), "Lorg/spongepowered/asm/mixin/Mixin;");
        if (about == null) return 0;
        int looked = 0;
        List<String> targets = new ArrayList<>();
        for (Object type : list(value(about, "value"))) targets.add(((Type) type).getInternalName());
        for (Object type : list(value(about, "targets"))) targets.add(((String) type).replace('.', '/'));
        for (String target : targets) {
            ClassNode game = load(target);
            // Named by a string, it may belong to a mod or to Lunar and is not here to look at.
            if (game == null) { if (value(about, "value") != null) missing.add(name + ": class " + target); continue; }
            for (FieldNode field : mixin.fields) {
                if (find(both(field.visibleAnnotations, field.invisibleAnnotations), "Lorg/spongepowered/asm/mixin/Shadow;") == null) continue;
                looked++;
                if (game.fields.stream().noneMatch(f -> f.name.equals(field.name) && f.desc.equals(field.desc))) missing.add(name + ": field " + target + "." + field.name + " " + field.desc);
            }
            for (MethodNode method : mixin.methods) for (AnnotationNode a : both(method.visibleAnnotations, method.invisibleAnnotations)) {
                if (a.desc.startsWith(INJECTION) && !a.desc.endsWith("/At;")) { looked++; injection(name, method, a, game); }
                else if (a.desc.equals("Lorg/spongepowered/asm/mixin/Shadow;")) {
                    looked++;
                    String plain = method.name.replaceFirst("^shadow\\$", "");
                    if (!has(game, plain, method.desc)) missing.add(name + ": method " + target + "." + plain + method.desc);
                } else if (a.desc.startsWith(GEN)) {
                    looked++;
                    String wanted = (String) value(a, "value");
                    boolean field = a.desc.endsWith("/Accessor;");
                    if (wanted == null) { wanted = method.name.replaceFirst(".*\\$", "").replaceFirst(field ? "^(get|set|is)" : "^(call|invoke)", ""); wanted = Character.toLowerCase(wanted.charAt(0)) + wanted.substring(1); }
                    String plain = wanted.replaceFirst("[(:].*", "");
                    if (field ? game.fields.stream().noneMatch(f -> f.name.equals(plain)) : game.methods.stream().noneMatch(m -> m.name.equals(plain) || plain.equals("<init>")))
                        missing.add(name + ": " + (field ? "field " : "method ") + target + "." + plain);
                }
            }
        }
        return looked;
    }

    private static void injection(String mixin, MethodNode handler, AnnotationNode a, ClassNode game) {
        List<MethodNode> in = new ArrayList<>();
        for (Object one : list(value(a, "method"))) {
            String wanted = ((String) one).replaceFirst("^L[^;(]+;", ""), name = wanted.replaceFirst("[(*].*", ""), desc = wanted.contains("(") ? wanted.substring(wanted.indexOf('(')) : null;
            boolean open = wanted.endsWith("*");
            for (MethodNode m : game.methods) if ((name.isEmpty() || (open ? m.name.startsWith(name) : m.name.equals(name))) && (desc == null || m.desc.equals(desc))) in.add(m);
        }
        String where = mixin + "." + handler.name + ": " + game.name + "." + list(value(a, "method"));
        Object required = value(a, "require");
        int least = required == null || (Integer) required < 0 ? 1 : (Integer) required;
        if (least == 0) return;
        if (in.isEmpty()) { missing.add(where); return; }
        int found = 0;
        List<String> asked = new ArrayList<>();
        for (Object at : list(value(a, "at"))) {
            AnnotationNode point = (AnnotationNode) at;
            asked.add(value(point, "value") + " " + Objects.toString(value(point, "target"), ""));
            Integer ordinal = (Integer) value(point, "ordinal");
            for (MethodNode m : in) {
                int here = count(m, (String) value(point, "value"), (String) value(point, "target"));
                found += ordinal == null || ordinal < 0 ? here : here > ordinal ? 1 : 0;
            }
        }
        if (found < least) missing.add(where + " at " + asked + ", found " + found + " of " + least);
    }

    /** How often a point is in a method. What we don't know how to look for counts as there. */
    private static int count(MethodNode m, String kind, String target) {
        kind = kind.replaceFirst(".*:", "");
        if (target == null || !(kind.startsWith("INVOKE") || kind.equals("FIELD") || kind.equals("NEW"))) {
            if (!kind.equals("RETURN")) return 1;
            int ends = 0;
            for (AbstractInsnNode i : m.instructions) if (i.getOpcode() >= Opcodes.IRETURN && i.getOpcode() <= Opcodes.RETURN) ends++;
            return ends;
        }
        String owner = target.startsWith("L") && target.contains(";") && target.indexOf(';') < (target + "(").indexOf('(') ? target.substring(1, target.indexOf(';')) : null, rest = owner == null ? target : target.substring(owner.length() + 2);
        int found = 0;
        for (AbstractInsnNode i : m.instructions) {
            if (kind.startsWith("INVOKE") && i instanceof MethodInsnNode call) {
                String name = rest.replaceFirst("\\(.*", ""), desc = rest.contains("(") ? rest.substring(rest.indexOf('(')) : null;
                if ((owner == null || owner.equals(call.owner)) && name.equals(call.name) && (desc == null || desc.equals(call.desc))) found++;
            } else if (kind.equals("FIELD") && i instanceof FieldInsnNode field) {
                String[] parts = rest.split(":");
                if ((owner == null || owner.equals(field.owner)) && parts[0].equals(field.name) && (parts.length < 2 || parts[1].equals(field.desc))) found++;
            } else if (kind.equals("NEW") && i.getOpcode() == Opcodes.NEW) {
                String type = target.contains(")") ? target.substring(target.indexOf(')') + 1) : target;
                if (((TypeInsnNode) i).desc.equals(type.replaceFirst("^L", "").replaceFirst(";$", ""))) found++;
            }
        }
        return found;
    }

    private static boolean has(ClassNode game, String name, String desc) { return game.methods.stream().anyMatch(m -> m.name.equals(name) && m.desc.equals(desc)); }

    private static ClassNode load(String name) throws Exception {
        if (known.containsKey(name)) return known.get(name);
        ClassNode node = null;
        for (ZipFile jar : jars) {
            ZipEntry entry = jar.getEntry(name + ".class");
            if (entry == null) continue;
            new ClassReader(jar.getInputStream(entry).readAllBytes()).accept(node = new ClassNode(), ClassReader.SKIP_DEBUG);
            break;
        }
        known.put(name, node);
        return node;
    }

    private static List<AnnotationNode> both(List<AnnotationNode> a, List<AnnotationNode> b) {
        List<AnnotationNode> all = new ArrayList<>();
        if (a != null) all.addAll(a);
        if (b != null) all.addAll(b);
        return all;
    }

    private static AnnotationNode find(List<AnnotationNode> all, String desc) { return all.stream().filter(a -> a.desc.equals(desc)).findFirst().orElse(null); }

    private static Object value(AnnotationNode a, String name) {
        if (a.values != null) for (int i = 0; i < a.values.size(); i += 2) if (a.values.get(i).equals(name)) return a.values.get(i + 1);
        return null;
    }

    private static List<?> list(Object value) { return value == null ? List.of() : value instanceof List<?> many ? many : List.of(value); }
}
