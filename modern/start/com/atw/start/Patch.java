package com.atw.start;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

/**
 * Puts our calls into the package's private copy of Lunar. Lunar's names change with every build, so each place is
 * found by what it does. A place that is missing or there twice ends the packaging with its name. Files that have
 * our calls already are left as they are.
 *
 * java -cp ATW-start.jar com.atw.start.Patch FOLDER              (Lunar's offline/multiver, every version but 1.8.9)
 * java -cp ATW-start.jar com.atw.start.Patch --classic FOLDER    (the same folder of 1.8.9)
 *
 * Any Java from 17 on will do, so it can also run on the player's computer after a download. All versions share the
 * three jars that change, so the folder may hold only one version. No file changes unless every place is found.
 */
public final class Patch implements Opcodes {
    static final String CACHE = "net/fabricmc/loader/atw/ClassCache", LAMBDAS = "net/fabricmc/loader/atw/Lambdas";
    private static final String GENESIS = "genesis-0.1.0-SNAPSHOT-all.jar", FABRIC = "lunar-fabric-mixins-0.1.0-SNAPSHOT-all.jar", LUNAR = "lunar.jar", COMMON = LUNAR;
    static final String CLASSIC = "net/fabricmc/loader/atw/Classic", MODELS = "com/moonsworth/lunar/genesis/lib/google/common/atw/Models";

    /** One change: which class, and what to do with it. */
    record Change(String name, Predicate<ClassNode> where, BiConsumer<ClassNode, Jar> what) {
        Change(String name, Predicate<ClassNode> where, Consumer<ClassNode> what) {
            this(name, where, (c, jar) -> what.accept(c));
        }
    }

    /** For a change that needs to know another class of the same jar. */
    interface Jar {
        ClassNode load(String name);
    }

    private Patch() {}

    public static void main(String[] args) {
        try {
            run(args);
        } catch (IOException | RuntimeException failed) {
            System.err.println(failed instanceof SystemError ? failed.getMessage() : "ATW cannot be put into Lunar's files: " + failed);
            System.exit(1);
        }
    }

    static void run(String... args) throws IOException {
        boolean classic = args.length == 2 && args[0].equals("--classic");
        if (!classic && args.length != 1) throw new SystemError("Usage: com.atw.start.Patch [--classic] FOLDER");
        Path folder = Path.of(args[args.length - 1]);
        Map<Path, Path> ready = new LinkedHashMap<>();
        try {
            if (classic) {
                patch(folder.resolve(GENESIS), classic(), ours(CACHE, LAMBDAS, LAMBDAS + "$About", LAMBDAS + "$Call", CLASSIC, MODELS), ready);
                patch(folder.resolve(COMMON), common(), Map.of(), ready);
            } else {
                patch(folder.resolve(GENESIS), genesis(), ours(CACHE, LAMBDAS, LAMBDAS + "$About", LAMBDAS + "$Call", "net/fabricmc/loader/atw/Archive"), ready);
                patch(folder.resolve(FABRIC), fabric(), Map.of(), ready);
                patch(folder.resolve(LUNAR), lunar(), Map.of(), ready);
            }
            // If one of these fails, the next run finishes the rest.
            for (Map.Entry<Path, Path> jar : ready.entrySet())
                try {
                    Files.move(jar.getValue(), jar.getKey(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException other) {
                    Files.move(jar.getValue(), jar.getKey(), StandardCopyOption.REPLACE_EXISTING);
                }
        } finally {
            for (Path part : ready.values()) Files.deleteIfExists(part);
        }
    }

    private static Map<String, byte[]> ours(String... names) throws IOException {
        Map<String, byte[]> ours = new LinkedHashMap<>();
        for (String name : names)
            try (InputStream in = Patch.class.getClassLoader().getResourceAsStream(name + ".class")) {
                ours.put(name + ".class", in.readAllBytes());
            }
        return ours;
    }

    // ---- the places

    static List<Change> genesis() {
        return List.of(
            new Change("the deferred class cache", c -> says(c, "not-cacheable") && says(c, "bake.zip"), Patch::deferred),
            new Change("what the class cache keeps", c -> says(c, "Loading baked classes..."), Patch::keeps),
            new Change("the start of the game", c -> c.name.equals("com/moonsworth/lunar/genesis/ClientGameBootstrap"), Patch::starting),
            new Change("the game's class loader", c -> "java/net/URLClassLoader".equals(c.superName) && says(c, "Genesis"), Patch::made),
            new Change("the mixin stages", c -> recipe(c, STAGES), Patch::stages),
            new Change("the game's mixin stage", c -> "java/net/URLClassLoader".equals(c.superName) && says(c, "Genesis"), Patch::service),
            new Change("the second log file", c -> c.name.endsWith("/ichor/util/FileLogger"), Patch::quiet),
            new Change("the checksums of the jars", c -> !uses(c, "java/util/zip/CheckedInputStream").isEmpty() && !uses(c, "java/security/MessageDigest").isEmpty() || !calls(c, "contents").isEmpty(), Patch::sums),
            new Change("Mixin's plugins", c -> c.name.equals("org/spongepowered/asm/mixin/transformer/PluginHandle"), Patch::plugins));
    }

    static List<Change> classic() {
        return List.of(
            new Change("the switch of the class cache", c -> c.name.equals("com/moonsworth/lunar/ichor/api/IchorAPI"), Patch::unlock),
            new Change("the name of the class cache", c -> c.name.equals("com/moonsworth/lunar/genesis/ClientGameBootstrap"), Patch::steady),
            new Change("the checksums of 1.8.9's files", c -> c.name.equals("com/moonsworth/lunar/genesis/ClientGameBootstrap"), Patch::listed),
            new Change("the reader of the class cache", c -> says(c, "Loading baked classes..."), Patch::parallel),
            new Change("the class loader of 1.8.9", c -> "java/net/URLClassLoader".equals(c.superName) && c.fields.stream().anyMatch(f -> f.desc.equals("Ljava/util/concurrent/ConcurrentMap;")), Patch::store));
    }

    static List<Change> common() {
        return List.of(
            new Change("the reader of the emotes", c -> c.name.equals("mchorse/emoticons/skin_n_bones/api/bobj/BOBJLoader"), Patch::emotes),
            new Change("the models of cosmetics", c -> recipe(c, MODEL), Patch::models),
            new Change("the animated cosmetics", c -> c.name.equals("software/bernie/geckolib3/GeckolibCosmeticManager"), Patch::animated));
    }

    static List<Change> fabric() {
        return List.of(new Change("the limit of the class cache", c -> !calls(c, "setClassCacheLevel").isEmpty(), Patch::limit));
    }

    static List<Change> lunar() {
        return List.of(
            new Change("the version line", c -> recipe(c, "Version \u0001") || recipe(c, VERSION) && (says(c, CUT) || says(c, NUMBER)) || says(c, CORNER), Patch::version),
            new Change("the middle of the HUD editor", c -> says(c, "btnCosmetics") && says(c, "addModsToRegion"), Patch::middle),
            new Change("the name in the HUD editor", c -> says(c, "btnCosmetics") && says(c, "addModsToRegion"), Patch::named),
            new Change("the frame of the HUD editor", c -> says(c, "btnCosmetics") && says(c, "addModsToRegion"), Patch::frameless),
            new Change("the colors of the HUD editor", c -> paints(c, TEAL) && paints(c, SELECTED) || paints(c, LINE) && paints(c, CHOSEN), Patch::white),
            new Change("the pages Lunar can open", c -> says(c, "Routing to %s"), Patch::shut),
            new Change("who gets the clicks", c -> says(c, "Routing to %s"), Patch::unheard),
            new Change("the opening of Lunar's pages", c -> says(c, "GameUI Render"), Patch::shut),
            new Change("the picture of Lunar's pages", c -> says(c, LOADING), Patch::unseen),
            new Change("the check for a blank menu", c -> !blank(c).isEmpty(), Patch::unchecking),
            new Change("the question before a world is left", c -> says(c, LEAVING), Patch::unasked),
            new Change("the messages Lunar shows", c -> says(c, "notification:clear") && says(c, "sound/friend_message.ogg"), Patch::silent),
            new Change("Lunar's profiles", c -> says(c, SWITCHES), Patch::profiles),
            new Change("the servers Lunar adds", c -> says(c, "pinned_manager.json"), Patch::servers),
            new Change("the switch of Lunar's minimap", c -> says(c, "MINIMAP") && says(c, "showDistantWaypoints") && says(c, "mapWidth"), Patch::mapped),
            new Change("the drawing of Lunar's minimap", c -> says(c, "minecraft:plains") && says(c, "%.2f, %.2f, %.2f"), Patch::drawn),
            new Change("the chunks of Lunar's minimap", c -> says(c, "lunar-map-manager-thread"), Patch::collected),
            new Change("the check of Lunar's own lists", c -> catalog(c) != null, Patch::unchecked),
            new Change("the player of Lunar's menu", c -> greets(c) != null, Patch::later),
            new Change("the age of that player", c -> ages(c) != null, Patch::ageless));
    }

    private static void limit(ClassNode c) {
        MethodInsnNode call = one("setClassCacheLevel", calls(c, "setClassCacheLevel"));
        call.owner = CACHE;
        call.name = "level";
        call.desc = "(Ljava/lang/Object;)V";
    }

    /** static void (pipeline, class loader, folder, names, verdict, flag): reads the cache if there is one, or records it. */
    private static void deferred(ClassNode c) {
        List<MethodNode> found = new ArrayList<>();
        for (MethodNode m : c.methods)
            if ((m.access & ACC_STATIC) != 0 && ldc(m, "not-cacheable") != null && m.desc.contains("Ljava/util/function/Supplier;")) found.add(m);
        MethodNode m = one("the method that reads or records", found);
        int folder = -1, at = 0;
        for (Type type : Type.getArgumentTypes(m.desc)) {
            if (folder < 0 && type.getInternalName().equals("java/nio/file/Path")) folder = at;
            at += type.getSize();
        }
        if (folder < 0) throw new Missing("its folder");
        List<MethodInsnNode> reads = new ArrayList<>();
        for (AbstractInsnNode i : m.instructions)
            if (i instanceof MethodInsnNode call && call.getOpcode() == INVOKEVIRTUAL && call.owner.equals(c.name) && call.desc.equals("()Z")) reads.add(call);
        MethodInsnNode read = one("reading the cache", reads);
        InsnList ours = new InsnList();
        ours.add(new LdcInsnNode(read.name));
        ours.add(new VarInsnNode(ALOAD, 1));
        ours.add(call("read", "(Ljava/lang/Object;Ljava/lang/String;Ljava/lang/ClassLoader;)Z"));
        m.instructions.insertBefore(read, ours);
        m.instructions.remove(read);
        written(c);
        rest(c);
        InsnList tell = new InsnList();
        tell.add(new VarInsnNode(ALOAD, folder));
        tell.add(call("folder", "(Ljava/nio/file/Path;)V"));
        m.instructions.insert(tell);
    }

    /** Before it writes, Lunar goes through all classes the game has not loaded: names in a TreeSet, then one after the other. */
    private static void rest(ClassNode c) {
        List<MethodNode> found = new ArrayList<>();
        for (MethodNode m : c.methods) if (m.desc.equals("(Ljava/util/concurrent/ConcurrentMap;)V") && !calls(m, "getSyntheticClasses", 0).isEmpty()) found.add(m);
        MethodNode m = one("the classes that are left", found);
        AbstractInsnNode seen = null;
        VarInsnNode names = null;
        String each = null;
        for (AbstractInsnNode i : m.instructions) {
            if (i instanceof MethodInsnNode call && call.owner.equals("java/util/TreeSet") && call.name.equals("<init>") && next(call) instanceof VarInsnNode set && set.getOpcode() == ASTORE) names = set;
            if (i instanceof TypeInsnNode type && type.getOpcode() == NEW && type.desc.equals("java/util/HashSet") && seen == null) seen = i;
            if (i instanceof MethodInsnNode call && call.owner.equals(c.name) && call.desc.equals("(Ljava/lang/String;Ljava/util/concurrent/ConcurrentMap;Ljava/util/Set;)V")) each = call.name;
        }
        if (names == null || seen == null || each == null) throw new Missing("the loop over the classes that are left");
        InsnList ours = new InsnList();
        ours.add(new VarInsnNode(ALOAD, 0));
        ours.add(new LdcInsnNode(each));
        ours.add(new VarInsnNode(ALOAD, names.var));
        ours.add(new VarInsnNode(ALOAD, 1));
        ours.add(call("rest", "(Ljava/lang/Object;Ljava/lang/String;Ljava/util/Set;Ljava/util/concurrent/ConcurrentMap;)V"));
        m.instructions.insertBefore(seen, ours);
    }

    private static List<MethodInsnNode> calls(MethodNode m, String name, int from) {
        List<MethodInsnNode> found = new ArrayList<>();
        for (AbstractInsnNode i : m.instructions) if (i instanceof MethodInsnNode call && call.name.equals(name)) found.add(call);
        return found.subList(Math.min(from, found.size()), found.size());
    }

    /** new TreeMap(classes), then the file, then its new name. */
    private static void written(ClassNode c) {
        List<MethodInsnNode> maps = new ArrayList<>(), moves = new ArrayList<>();
        Map<MethodInsnNode, MethodNode> in = new LinkedHashMap<>();
        for (MethodNode m : c.methods)
            for (AbstractInsnNode i : m.instructions)
                if (i instanceof MethodInsnNode call) {
                    if (call.owner.equals("java/util/TreeMap") && call.name.equals("<init>") && call.desc.equals("(Ljava/util/Map;)V")) maps.add(call);
                    else if (call.owner.equals("java/nio/file/Files") && call.name.equals("move")) moves.add(call);
                    else continue;
                    in.put(call, m);
                }
        MethodInsnNode map = one("the classes to write", maps), move = one("the new file's name", moves);
        if (in.get(map) != in.get(move)) throw new Missing("writing in one method");
        InsnList ours = new InsnList();
        ours.add(new InsnNode(DUP));
        ours.add(call("writing", "(Ljava/util/Map;)V"));
        in.get(map).instructions.insert(map, ours);
        in.get(move).instructions.insert(move, call("written", "()V"));
    }

    private static void keeps(ClassNode c) {
        List<MethodNode> found = new ArrayList<>();
        for (MethodNode m : c.methods) if (m.desc.equals("(Ljava/lang/String;)Z") && ldc(m, "srg.net.optifine") != null) found.add(m);
        MethodNode m = one("the choice of classes", found);
        List<InsnNode> ends = new ArrayList<>();
        for (AbstractInsnNode i : m.instructions) if (i.getOpcode() == IRETURN) ends.add((InsnNode) i);
        if (ends.isEmpty()) throw new Missing("its answer");
        for (InsnNode end : ends) {
            InsnList ours = new InsnList();
            ours.add(new VarInsnNode(ALOAD, 0));
            ours.add(new InsnNode(SWAP));
            ours.add(call("keeps", "(Ljava/lang/String;Z)Z"));
            m.instructions.insertBefore(end, ours);
        }
    }

    private static void starting(ClassNode c) {
        List<LdcInsnNode> found = new ArrayList<>();
        MethodNode in = null;
        for (MethodNode m : c.methods) {
            LdcInsnNode line = ldc(m, "LUNARCLIENT_STATUS_PREINIT");
            if (line == null) continue;
            found.add(line);
            in = m;
        }
        LdcInsnNode line = one("LUNARCLIENT_STATUS_PREINIT", found);
        if (line.getPrevious() == null || line.getPrevious().getOpcode() != GETSTATIC) throw new Missing("System.out before it");
        // Lunar has just made the game's class loader the thread's own.
        InsnList ours = new InsnList();
        ours.add(new MethodInsnNode(INVOKESTATIC, "java/lang/Thread", "currentThread", "()Ljava/lang/Thread;", false));
        ours.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/Thread", "getContextClassLoader", "()Ljava/lang/ClassLoader;", false));
        ours.add(call("starting", "(Ljava/lang/ClassLoader;)V"));
        in.instructions.insertBefore(line.getPrevious(), ours);
    }

    /** Every class the game's loader hands out, also those it had already. */
    private static void made(ClassNode c) {
        List<MethodNode> found = new ArrayList<>();
        for (MethodNode m : c.methods) if (m.name.equals("findClass") && m.desc.equals("(Ljava/lang/String;)Ljava/lang/Class;")) found.add(m);
        MethodNode m = one("findClass", found);
        int ends = 0;
        for (AbstractInsnNode i : m.instructions.toArray()) {
            if (i.getOpcode() != ARETURN) continue;
            ends++;
            m.instructions.insertBefore(i, new InsnNode(DUP));
            m.instructions.insertBefore(i, call("made", "(Ljava/lang/Class;)V"));
        }
        if (ends == 0) throw new Missing("its answer");
        List<MethodInsnNode> origins = new ArrayList<>();
        MethodNode in = null;
        String desc = "(Ljava/lang/ClassLoader;Ljava/lang/ClassLoader;Ljava/lang/String;Ljava/util/Map;)Ljava/security/ProtectionDomain;";
        for (MethodNode each : c.methods)
            for (AbstractInsnNode i : each.instructions)
                if (i instanceof MethodInsnNode call && call.getOpcode() == INVOKESTATIC && call.desc.equals(desc)) {
                    origins.add(call);
                    in = each;
                }
        MethodInsnNode origin = one("where a class is from", origins);
        InsnList ours = new InsnList();
        ours.add(new LdcInsnNode(origin.owner.replace('/', '.')));
        ours.add(new LdcInsnNode(origin.name));
        ours.add(call("domain", desc.replace(")", "Ljava/lang/String;Ljava/lang/String;)")));
        in.instructions.insertBefore(origin, ours);
        in.instructions.remove(origin);
    }

    /** Lunar opens this file again for each word it prints, and all of it is in the launcher's log. */
    private static void quiet(ClassNode c) {
        List<MethodNode> found = new ArrayList<>();
        for (MethodNode m : c.methods) if (m.name.equals("saveToFile") && m.desc.equals("(Ljava/lang/String;)V")) found.add(m);
        nothing(one("saveToFile", found));
    }

    private static void nothing(MethodNode m) {
        m.instructions.clear();
        m.instructions.add(new InsnNode(NOP));
        m.instructions.add(new InsnNode(RETURN));
        m.tryCatchBlocks.clear();
        m.localVariables = null;
    }

    /** Lunar reads its jars to the last byte to give them a number. The list at the end of a jar says as much. */
    private static void sums(ClassNode c) {
        MethodNode m = one("the checksum of a file", uses(c, "java/util/zip/CheckedInputStream"));
        if (!m.desc.equals("(Ljava/nio/file/Path;)Ljava/lang/String;") || (m.access & ACC_STATIC) == 0) throw new Missing("a checksum of a file as text");
        m.instructions.clear();
        m.instructions.add(new VarInsnNode(ALOAD, 0));
        m.instructions.add(call("contents", "(Ljava/nio/file/Path;)Ljava/lang/String;"));
        m.instructions.add(new InsnNode(ARETURN));
        m.tryCatchBlocks.clear();
        m.localVariables = null;
    }

    /** The methods that make one of these. */
    private static List<MethodNode> uses(ClassNode c, String type) {
        List<MethodNode> found = new ArrayList<>();
        for (MethodNode m : c.methods)
            for (AbstractInsnNode i : m.instructions)
                if (i instanceof MethodInsnNode call && call.owner.equals(type) && (call.name.equals("<init>") || call.name.equals("getInstance"))) {
                    found.add(m);
                    break;
                }
        return found;
    }

    private static final String SWITCH = "atw.classCache";

    /**
     * Weave turns the class cache off in every Lunar it starts (ichor.prebakeClasses). Its own changes come later, when
     * Java defines a class, and never reach the cache. So Lunar asks for a switch of ours.
     */
    private static void unlock(ClassNode c) {
        List<LdcInsnNode> found = new ArrayList<>();
        for (MethodNode m : c.methods) if (ldc(m, "ichor.prebakeClasses") != null) found.add(ldc(m, "ichor.prebakeClasses"));
        one("ichor.prebakeClasses", found).cst = SWITCH;
    }

    /** The folder's name is made from the version, whose hash is another one at every start. Its words are always the same. */
    private static void steady(ClassNode c) {
        List<MethodInsnNode> found = new ArrayList<>();
        MethodNode in = null;
        for (MethodNode m : c.methods)
            for (AbstractInsnNode i : m.instructions)
                if (i instanceof MethodInsnNode call && call.owner.equals("java/util/Objects") && call.name.equals("hash")) {
                    found.add(call);
                    in = m;
                }
        MethodInsnNode call = one("Objects.hash", found);
        in.instructions.insertBefore(call, new MethodInsnNode(INVOKESTATIC, "java/util/Arrays", "toString", "([Ljava/lang/Object;)Ljava/lang/String;", false));
        in.instructions.set(call, new MethodInsnNode(INVOKEVIRTUAL, "java/lang/String", "hashCode", "()I", false));
    }

    /** The folder of the cache is named after what is in every jar. Lunar reads them to the last byte for that, 100 MB at each start. */
    private static void listed(ClassNode c) {
        List<InvokeDynamicInsnNode> found = new ArrayList<>();
        for (MethodNode m : c.methods)
            for (AbstractInsnNode i : m.instructions)
                if (i instanceof InvokeDynamicInsnNode d && d.bsmArgs.length == 3 && d.bsmArgs[1] instanceof Handle h && h.getTag() == H_INVOKESTATIC && h.getDesc().equals("(Ljava/nio/file/Path;)Ljava/lang/String;")) found.add(d);
        InvokeDynamicInsnNode d = one("the checksum of a file", found);
        d.bsmArgs[1] = new Handle(H_INVOKESTATIC, CLASSIC, "sum", "(Ljava/nio/file/Path;)Ljava/lang/String;", false);
    }

    /** for (entry : zip.entries()) classes.put(name, zip.getInputStream(entry).readAllBytes()): ours has them unpacked on several threads by then. */
    private static void parallel(ClassNode c) {
        List<MethodInsnNode> lists = new ArrayList<>(), streams = new ArrayList<>();
        for (MethodNode m : c.methods) {
            if (ldc(m, "Loading baked classes...") == null) continue;
            for (AbstractInsnNode i : m.instructions)
                if (i instanceof MethodInsnNode call && call.owner.equals("java/util/zip/ZipFile")) {
                    if (call.name.equals("entries")) lists.add(call);
                    if (call.name.equals("getInputStream")) streams.add(call);
                }
        }
        for (MethodInsnNode call : new MethodInsnNode[] {one("the list of the cache", lists), one("a class of the cache", streams)}) {
            call.setOpcode(INVOKESTATIC);
            call.owner = CLASSIC;
            call.desc = call.desc.replace("(", "(Ljava/util/zip/ZipFile;");
        }
    }

    private static final String MODEL = "Could not load the model at \u0001 for cosmetic \u0001 since it does not exist";

    /** Most packages have no models of Lunar's cosmetics. It would look for each of them and write a line about it, 1,300 in all. */
    private static void models(ClassNode c) {
        List<MethodNode> found = new ArrayList<>();
        for (MethodNode m : c.methods) if (m.name.equals("load") && m.desc.equals("()V")) found.add(m);
        MethodNode m = one("load", found);
        LabelNode on = new LabelNode();
        InsnList ours = new InsnList();
        ours.add(new MethodInsnNode(INVOKESTATIC, MODELS, "cosmetics", "()Z", false));
        ours.add(new JumpInsnNode(IFNE, on));
        ours.add(new InsnNode(RETURN));
        ours.add(on);
        ours.add(new FrameNode(F_SAME, 0, null, 0, null));
        m.instructions.insert(ours);
    }

    private static void animated(ClassNode c) {
        List<MethodInsnNode> found = new ArrayList<>();
        for (MethodNode m : c.methods)
            if (m.name.equals("reloadCosmetics"))
                for (AbstractInsnNode i : m.instructions)
                    if (i instanceof MethodInsnNode call && call.owner.equals("java/util/Map") && call.name.equals("values")) found.add(call);
        MethodInsnNode call = one("the list of cosmetics", found);
        call.setOpcode(INVOKESTATIC);
        call.owner = MODELS;
        call.name = "cosmetics";
        call.desc = "(Ljava/util/Map;)Ljava/util/Collection;";
        call.itf = false;
    }

    /** findClass: a look into the cache, or a way through everything, whose result has a name and bytes. */
    private static void store(ClassNode c) {
        List<MethodNode> found = new ArrayList<>();
        for (MethodNode m : c.methods) if (m.name.equals("findClass") && m.desc.equals("(Ljava/lang/String;)Ljava/lang/Class;")) found.add(m);
        MethodNode m = one("findClass", found);
        List<AbstractInsnNode> looks = new ArrayList<>(), keeps = new ArrayList<>();
        for (AbstractInsnNode i : m.instructions)
            if (i instanceof MethodInsnNode call && call.owner.equals("java/util/concurrent/ConcurrentMap")) {
                if (call.name.equals("get")) looks.add(next(call));
                if (call.name.equals("put")) keeps.add(call);
            }
        AbstractInsnNode look = one("the look into the cache", looks), keep = one("filling the cache", keeps);
        if (look.getOpcode() != CHECKCAST) throw new Missing("the bytes from the cache");
        // ... result.name(), result.bytes(), put
        AbstractInsnNode bytes = before(keep), of = before(bytes), name = before(of), result = before(name);
        if (!(bytes instanceof MethodInsnNode b && b.desc.equals("()[B") && name instanceof MethodInsnNode n && n.desc.equals("()Ljava/lang/String;") && result instanceof VarInsnNode v && result.getOpcode() == ALOAD))
            throw new Missing("the result's name and bytes");
        AbstractInsnNode made = result;
        while (made != null && !(made instanceof VarInsnNode set && made.getOpcode() == ASTORE && set.var == v.var)) made = made.getPrevious();
        if (made == null || !(before(made) instanceof MethodInsnNode)) throw new Missing("where the result comes from");
        InsnList tell = new InsnList();
        for (AbstractInsnNode i : new AbstractInsnNode[] {result, name, of, bytes}) tell.add(i.clone(Map.of()));
        tell.add(new VarInsnNode(ALOAD, 1));
        tell.add(new MethodInsnNode(INVOKESTATIC, CLASSIC, "made", "(Ljava/lang/String;[BLjava/lang/String;)V", false));
        m.instructions.insert(made, tell);
        InsnList ask = new InsnList();
        ask.add(new VarInsnNode(ALOAD, 1));
        ask.add(new VarInsnNode(ALOAD, 0));
        ask.add(new MethodInsnNode(INVOKESTATIC, CLASSIC, "more", "([BLjava/lang/String;Ljava/lang/ClassLoader;)[B", false));
        m.instructions.insert(look, ask);
    }

    /** The instruction before or after, past labels and line numbers. */
    private static AbstractInsnNode before(AbstractInsnNode i) {
        do i = i.getPrevious(); while (i != null && i.getOpcode() < 0);
        if (i == null) throw new Missing("an instruction before");
        return i;
    }

    private static AbstractInsnNode next(AbstractInsnNode i) {
        do i = i.getNext(); while (i != null && i.getOpcode() < 0);
        if (i == null) throw new Missing("an instruction after");
        return i;
    }

    private static void emotes(ClassNode c) {
        List<MethodNode> found = new ArrayList<>();
        for (MethodNode m : c.methods) if (m.name.equals("readData") && m.desc.startsWith("(Ljava/io/InputStream;)L") && (m.access & ACC_STATIC) != 0) found.add(m);
        MethodNode m = one("readData", found);
        MethodNode ours = new MethodNode(m.access, m.name, m.desc, m.signature, m.exceptions.toArray(new String[0]));
        ours.visitLdcInsn(Type.getObjectType(c.name));
        ours.visitVarInsn(ALOAD, 0);
        ours.visitMethodInsn(INVOKESTATIC, MODELS, "read", "(Ljava/lang/Class;Ljava/io/InputStream;)Ljava/lang/Object;", false);
        ours.visitTypeInsn(CHECKCAST, Type.getReturnType(m.desc).getInternalName());
        ours.visitInsn(ARETURN);
        m.name = "atw$readData";
        c.methods.add(ours);
    }

    private static final String STAGES = "Mixin runtimes prepared in \u0001ms";

    /** The one private method that gives a stage's class loader. The game's own loader has to ask it. */
    private static MethodNode stage(ClassNode c) {
        List<MethodNode> found = new ArrayList<>();
        for (MethodNode m : c.methods) {
            Type[] given = Type.getArgumentTypes(m.desc);
            if ((m.access & (ACC_STATIC | ACC_SYNTHETIC)) == 0 && given.length == 2 && given[0].getSort() == Type.OBJECT && given[1].getInternalName().equals("java/lang/ClassLoader")
                && Type.getReturnType(m.desc).getSort() == Type.OBJECT && calls(m, "computeIfAbsent")) found.add(m);
        }
        return one("a stage's class loader", found);
    }

    private static void stages(ClassNode c) {
        MethodNode m = stage(c);
        m.access = m.access & ~(ACC_PRIVATE | ACC_PROTECTED) | ACC_PUBLIC;
    }

    /**
     * Mixin's service, which some plugins ask for files, wants to know the mixin stage of the loader it is in. Lunar
     * says so when it starts the mixins. A cached start only makes the stage: public void atw$service().
     */
    private static void service(ClassNode c, Jar jar) {
        String pipeline = null, manager = null, ask = null, stages = null, stage = null;
        MethodNode get = null;
        for (FieldNode f : c.fields) {
            if (!f.desc.startsWith("Lcom/moonsworth/")) continue;
            ClassNode type = jar.load(f.desc.substring(1, f.desc.length() - 1));
            if (type == null) continue;
            for (MethodNode m : type.methods) {
                Type back = Type.getReturnType(m.desc);
                if (!m.desc.startsWith("()Lcom/moonsworth/") || (m.access & (ACC_STATIC | ACC_PUBLIC)) != ACC_PUBLIC) continue;
                ClassNode held = jar.load(back.getInternalName());
                // A stage's class loader knows the same manager, but it is what is still missing here.
                if (held == null || !recipe(held, STAGES) || Type.getReturnType(stage(held).desc).getDescriptor().equals(f.desc)) continue;
                pipeline = f.name + " " + f.desc;
                ask = m.name;
                manager = held.name;
                get = stage(held);
            }
        }
        if (pipeline == null) throw new Missing("the pipeline");
        String loader = Type.getReturnType(get.desc).getDescriptor(), field = null;
        for (FieldNode f : c.fields) if (f.desc.equals(loader)) field = f.name;
        if (field == null) throw new Missing("the stage's place");
        ClassNode boot = jar.load("com/moonsworth/lunar/genesis/ClientGameBootstrap");
        if (boot != null)
            for (MethodNode m : boot.methods)
                for (AbstractInsnNode i : m.instructions)
                    if (i instanceof FieldInsnNode f && f.getOpcode() == GETSTATIC && f.name.equals("EXTERNAL_REMAP")) stages = f.owner;
        ClassNode names = stages == null ? null : jar.load(stages);
        if (names != null) for (FieldNode f : names.fields) if (f.name.equals("MIXIN")) stage = f.desc;
        if (stage == null) throw new Missing("the stage MIXIN");
        String[] held = pipeline.split(" ");
        MethodNode m = new MethodNode(ACC_PUBLIC, "atw$service", "()V", null, null);
        m.visitVarInsn(ALOAD, 0);
        m.visitVarInsn(ALOAD, 0);
        m.visitFieldInsn(GETFIELD, c.name, held[0], held[1]);
        m.visitMethodInsn(INVOKEVIRTUAL, held[1].substring(1, held[1].length() - 1), ask, "()L" + manager + ";", false);
        m.visitFieldInsn(GETSTATIC, stages, "MIXIN", stage);
        m.visitVarInsn(ALOAD, 0);
        m.visitMethodInsn(INVOKEVIRTUAL, manager, get.name, get.desc, false);
        m.visitFieldInsn(PUTFIELD, c.name, field, loader);
        m.visitInsn(RETURN);
        c.methods.add(m);
    }

    private static boolean calls(MethodNode m, String name) {
        for (AbstractInsnNode i : m.instructions) if (i instanceof MethodInsnNode call && call.name.equals(name)) return true;
        return false;
    }

    private static final String VERSION = "ATW Client \u0001", NUMBER = System.getProperty("atw.version", "1.0.0");

    /** What the first ATW Client did there: it kept the number of Minecraft, up to the bracket. */
    private static final String CUT = " \\(";

    private static final String CORNER = " nothing in the corner";

    /** "Version 1.21.11 (v2.23.43-2651)" and a logo in the corners of Minecraft's own screens, such as the inventory: nothing is there now. The number is in our main menu. */
    private static void version(ClassNode c) {
        for (MethodNode m : c.methods) if ((m.access & ACC_STATIC) != 0 && m.desc.endsWith(")V") && (joins(m, "Version \u0001") || joins(m, VERSION))) {
            only(m, CORNER);
            return;
        }
        numbered(c);
    }

    private static boolean joins(MethodNode m, String recipe) {
        for (AbstractInsnNode i : m.instructions) if (i instanceof InvokeDynamicInsnNode joined && joined.bsmArgs.length == 1 && recipe.equals(joined.bsmArgs[0])) return true;
        return false;
    }

    /** Where the line is a text of its own it becomes "ATW Client 1.0.0". */
    private static void numbered(ClassNode c) {
        for (MethodNode m : c.methods) {
            LdcInsnNode cut = recipe(c, VERSION) ? ldc(m, CUT) : null;
            if (cut == null) continue;
            // The bracket, split, 0 and the first part become our number.
            for (int i = 0; i < 3; i++) m.instructions.remove(cut.getNext());
            m.instructions.insertBefore(cut, new InsnNode(POP));
            cut.cst = NUMBER;
            return;
        }
        List<InvokeDynamicInsnNode> found = new ArrayList<>();
        MethodNode in = null;
        for (MethodNode m : c.methods)
            for (AbstractInsnNode i : m.instructions)
                if (i instanceof InvokeDynamicInsnNode joined && joined.bsmArgs.length == 1 && "Version \u0001".equals(joined.bsmArgs[0])) {
                    found.add(joined);
                    in = m;
                }
        InvokeDynamicInsnNode joined = one("the line itself", found);
        joined.bsmArgs[0] = VERSION;
        InsnList list = new InsnList();
        list.add(new InsnNode(POP));
        list.add(new LdcInsnNode(NUMBER));
        in.instructions.insertBefore(joined, list);
    }

    private static final String MIDDLE = "atw$middle";

    /**
     * Lunar's logo and the three buttons in the middle of its HUD editor are never there: ours are, which the game draws (skin/HudMenu.java). The same goes for its
     * other buttons, a question mark and an eye in the corner.
     */
    private static void middle(ClassNode c, Jar jar) {
        List<MethodNode> logos = new ArrayList<>(), makers = new ArrayList<>();
        for (MethodNode m : c.methods) {
            if (ldc(m, "LUNAR") != null && ldc(m, "CLIENT") != null && m.desc.endsWith(")V")) logos.add(m);
            if (m.name.equals("<init>") && ldc(m, "btnCosmetics") != null) makers.add(m);
        }
        MethodNode logo = one("its logo", logos), maker = one("its buttons", makers);
        String supplier = "Ljava/util/function/BooleanSupplier;";
        InvokeDynamicInsnNode made = null;
        MethodInsnNode when = null;
        String buttons = null;
        for (AbstractInsnNode i : maker.instructions)
            if (when == null && i instanceof MethodInsnNode call && call.getOpcode() == INVOKEVIRTUAL && call.desc.equals("(" + supplier + ")V") && call.getPrevious() instanceof InvokeDynamicInsnNode lambda)
                for (AbstractInsnNode back = lambda.getPrevious(); back != null && buttons == null; back = back.getPrevious())
                    if (back instanceof FieldInsnNode field && field.getOpcode() == GETFIELD) {
                        buttons = field.desc;
                        when = call;
                        made = lambda;
                    }
        if (when == null) throw new Missing("when its buttons are there");
        List<String> names = new ArrayList<>();
        List<FieldNode> others = new ArrayList<>();
        for (FieldNode field : c.fields) if (field.desc.equals(buttons)) names.add(field.name);
        if (names.size() != 3) throw new Missing("its three buttons");
        ClassNode button = jar.load(Type.getType(buttons).getInternalName());
        String parent = button == null ? null : button.superName;
        for (FieldNode field : c.fields) {
            if (parent == null || parent.equals("java/lang/Object") || field.desc.equals(buttons) || !field.desc.startsWith("L") || (field.access & ACC_STATIC) != 0) continue;
            ClassNode other = jar.load(Type.getType(field.desc).getInternalName());
            if (other != null && parent.equals(other.superName)) others.add(field);
        }
        MethodNode never = new MethodNode(ACC_PRIVATE | ACC_STATIC | ACC_SYNTHETIC, MIDDLE, "()Z", null, null);
        never.visitInsn(ICONST_0);
        never.visitInsn(IRETURN);
        never.visitMaxs(1, 0);
        for (AbstractInsnNode end : maker.instructions.toArray()) {
            if (end.getOpcode() != RETURN) continue;
            InsnList list = new InsnList();
            for (String name : names) {
                list.add(new VarInsnNode(ALOAD, 0));
                list.add(new FieldInsnNode(GETFIELD, c.name, name, buttons));
                list.add(new InvokeDynamicInsnNode("getAsBoolean", "()" + supplier, made.bsm, Type.getType("()Z"), new Handle(H_INVOKESTATIC, c.name, MIDDLE, "()Z", false), Type.getType("()Z")));
                list.add(new MethodInsnNode(INVOKEVIRTUAL, when.owner, when.name, when.desc, false));
            }
            for (FieldNode field : others) {
                list.add(new VarInsnNode(ALOAD, 0));
                list.add(new FieldInsnNode(GETFIELD, c.name, field.name, field.desc));
                list.add(new InvokeDynamicInsnNode("getAsBoolean", "()" + supplier, made.bsm, Type.getType("()Z"), new Handle(H_INVOKESTATIC, c.name, MIDDLE, "()Z", false), Type.getType("()Z")));
                list.add(new MethodInsnNode(INVOKEVIRTUAL, Type.getType(field.desc).getInternalName(), when.name, when.desc, false));
            }
            maker.instructions.insertBefore(end, list);
        }
        maker.maxStack = Math.max(maker.maxStack, 2);
        // LUNAR next to CLIENT is what named() looks for, so the words stay behind the return.
        LabelNode after = new LabelNode();
        InsnList first = new InsnList();
        first.add(new MethodInsnNode(INVOKESTATIC, c.name, MIDDLE, "()Z", false));
        first.add(new JumpInsnNode(IFNE, after));
        first.add(new InsnNode(RETURN));
        first.add(after);
        first.add(new FrameNode(F_SAME, 0, null, 0, null));
        logo.instructions.insert(first);
        logo.maxStack = Math.max(logo.maxStack, 1);
        c.methods.add(never);
    }

    /** Lunar's aquamarine around the screen, a chosen item and its handles, and the white our editor on 1.8.9 has there. One digit off the usual, so that the class is found again. */
    private static final int TEAL = 0xFF7FFFD4, SELECTED = 0x507FFFD4, LINE = 0x88FFFFFE, CHOSEN = 0x26FFFFFE;

    private static boolean paints(ClassNode c, int color) {
        for (MethodNode m : c.methods) for (AbstractInsnNode i : m.instructions) if (i instanceof LdcInsnNode number && number.cst instanceof Integer value && value == color) return true;
        return false;
    }

    /** The edge of what waits there for reporting a bug to Lunar. It runs around the whole screen, in cyan. */
    private static final int FRAME = 0x5500FFFF, UNSEEN = 0x00FFFFFE;

    private static void frameless(ClassNode c) {
        if (!paints(c, FRAME) && !paints(c, UNSEEN)) throw new Missing("the color of the frame");
        for (MethodNode m : c.methods) for (AbstractInsnNode i : m.instructions) if (i instanceof LdcInsnNode number && number.cst instanceof Integer value && value == FRAME) number.cst = UNSEEN;
    }

    /** The same class has the question mark in the corner, which explains Lunar's editor: its list of buttons is empty now. */
    private static void white(ClassNode c) {
        List<MethodInsnNode> lists = new ArrayList<>();
        MethodNode in = null;
        for (MethodNode m : c.methods) if (m.desc.equals("()Ljava/util/List;") && ldc(m, "help") != null) for (AbstractInsnNode i : m.instructions) if (i instanceof MethodInsnNode call && call.owner.equals("java/util/List") && call.name.equals("of")) {
            lists.add(call);
            in = m;
        }
        MethodInsnNode list = one("its question mark", lists);
        if (!list.desc.equals("(Ljava/lang/Object;)Ljava/util/List;")) throw new Missing("one question mark");
        in.instructions.insertBefore(list, new InsnNode(POP));
        list.desc = "()Ljava/util/List;";
        for (MethodNode m : c.methods) for (AbstractInsnNode i : m.instructions) if (i instanceof LdcInsnNode number && number.cst instanceof Integer value) number.cst = value == TEAL ? LINE : value == SELECTED ? CHOSEN : value;
    }

    // ---- Lunar's own pages. All of them are one web page; a route such as "/locker" says which part of it is shown.

    /** What has no place in ATW: a page with one of these routes cannot be opened. Each ends with a comma. */
    static final String SHUT = "/server_discovery,/multiplayer_wrapped,/language,/locker,/emote_wheel,/spray_wheel,/shader_cloak_editor,/screenshot_upload,/store_preview_escape_menu,/profile_import,/profile_share,";
    private static final String CLOSED = "atw$shut", SEEN = "atw$seen", LOADING = "loadingInterface", PATH = "()Ljava/lang/String;", TEXT = "Ljava/lang/String;";

    /** The method that goes to a route, and the one that puts a page on the screen, end at once for a page that is shut. */
    private static void shut(ClassNode c) {
        List<MethodNode> found = new ArrayList<>();
        for (MethodNode m : c.methods) {
            Type[] given = Type.getArgumentTypes(m.desc);
            if ((m.access & ACC_STATIC) != 0 || !m.desc.endsWith(")V") || given.length < 2 || given[0].getSort() != Type.OBJECT) continue;
            if (ldc(m, "Routing to %s") != null || given.length == 2 && calls(m, "bridge$displayScreen")) found.add(m);
        }
        MethodNode open = one("where a page is opened", found);
        MethodNode m = new MethodNode(ACC_PRIVATE | ACC_STATIC | ACC_SYNTHETIC, CLOSED, "(" + TEXT + ")Z", null, null);
        m.visitLdcInsn(SHUT);
        m.visitVarInsn(ALOAD, 0);
        m.visitLdcInsn(",");
        m.visitMethodInsn(INVOKEVIRTUAL, "java/lang/String", "concat", "(" + TEXT + ")" + TEXT, false);
        m.visitMethodInsn(INVOKEVIRTUAL, "java/lang/String", "contains", "(Ljava/lang/CharSequence;)Z", false);
        m.visitInsn(IRETURN);
        c.methods.add(m);
        InsnList path = new InsnList();
        path.add(new VarInsnNode(ALOAD, 1));
        path.add(new MethodInsnNode(INVOKEVIRTUAL, Type.getArgumentTypes(open.desc)[0].getInternalName(), "getPath", PATH, false));
        leave(c, open, path, CLOSED, IFEQ);
    }

    /**
     * Lunar's main menu opens unseen behind ours whenever the title screen is asked for, sometimes only after ours is there. Its start waits for that page, so it has to open.
     * But Lunar gives every click and key to the page that is open, and ours would hear nothing. The method that is asked about it says no for that one.
     */
    private static void unheard(ClassNode c) {
        MethodNode open = one("where a page is opened", c.methods.stream().filter(m -> ldc(m, "Routing to %s") != null).toList());
        String route = Type.getArgumentTypes(open.desc)[0].getDescriptor();
        Set<String> kept = new HashSet<>();
        for (AbstractInsnNode i : open.instructions) if (i.getOpcode() == PUTFIELD && i instanceof FieldInsnNode field && field.owner.equals(c.name) && field.desc.equals(route)) kept.add(field.name);
        String page = one("the page that is open", new ArrayList<>(kept));
        List<MethodNode> asked = new ArrayList<>();
        for (MethodNode m : c.methods) {
            if ((m.access & ACC_STATIC) != 0 || (m.access & ACC_PUBLIC) == 0 || !m.desc.equals("()Z")) continue;
            List<AbstractInsnNode> first = new ArrayList<>();
            for (AbstractInsnNode i : m.instructions) if (i.getOpcode() >= 0 && first.size() < 3) first.add(i);
            if (first.size() == 3 && first.get(1) instanceof FieldInsnNode field && field.name.equals(page) && field.desc.equals(route)
                    && first.get(2) instanceof MethodInsnNode call && call.desc.equals("()Z")) asked.add(m);
        }
        MethodNode m = one("whether the page gets the input", asked);
        LabelNode theirs = new LabelNode();
        InsnList ours = new InsnList();
        ours.add(new LdcInsnNode(HOME));
        ours.add(new VarInsnNode(ALOAD, 0));
        ours.add(new FieldInsnNode(GETFIELD, c.name, page, route));
        ours.add(new MethodInsnNode(INVOKEVIRTUAL, Type.getType(route).getInternalName(), "getPath", PATH, false));
        ours.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/String", "equals", "(Ljava/lang/Object;)Z", false));
        ours.add(new JumpInsnNode(IFEQ, theirs));
        ours.add(new InsnNode(ICONST_0));
        ours.add(new InsnNode(IRETURN));
        ours.add(theirs);
        ours.add(new FrameNode(F_SAME, 0, null, 0, null));
        m.instructions.insert(ours);
        m.maxStack = Math.max(m.maxStack, 2);
    }

    static final String HOME = "/home";

    /**
     * The screen around such a page draws nothing until our menus have named its route in the system property atw.page. They do that for the few pages
     * we use, once the page wears our look. Without them, whatever went wrong, there is nothing to see. The picture Lunar shows meanwhile, its logo and "Loading interface", is gone.
     */
    private static void unseen(ClassNode c) {
        List<MethodNode> waits = new ArrayList<>(), draws = new ArrayList<>();
        for (MethodNode m : c.methods) if (ldc(m, LOADING) != null) waits.add(m);
        MethodNode wait = one("its picture for the time until then", waits);
        for (MethodNode m : c.methods) for (AbstractInsnNode i : m.instructions) if (i instanceof MethodInsnNode call && call.owner.equals(c.name) && call.name.equals(wait.name) && call.desc.equals(wait.desc) && !draws.contains(m)) draws.add(m);
        MethodNode draw = one("where it is drawn", draws);
        String route = null;
        for (MethodNode m : c.methods) if (m.name.equals("<init>") && Type.getArgumentTypes(m.desc).length > 0) route = Type.getArgumentTypes(m.desc)[0].getDescriptor();
        String kind = route;
        FieldNode field = one("its route", c.fields.stream().filter(f -> f.desc.equals(kind)).toList());
        MethodNode m = new MethodNode(ACC_PRIVATE | ACC_STATIC | ACC_SYNTHETIC, SEEN, "(" + TEXT + ")Z", null, null);
        m.visitVarInsn(ALOAD, 0);
        m.visitLdcInsn("atw.page");
        m.visitMethodInsn(INVOKESTATIC, "java/lang/System", "getProperty", "(" + TEXT + ")" + TEXT, false);
        m.visitMethodInsn(INVOKEVIRTUAL, "java/lang/String", "equals", "(Ljava/lang/Object;)Z", false);
        m.visitInsn(IRETURN);
        c.methods.add(m);
        InsnList path = new InsnList();
        path.add(new VarInsnNode(ALOAD, 0));
        path.add(new FieldInsnNode(GETFIELD, c.name, field.name, field.desc));
        path.add(new MethodInsnNode(INVOKEVIRTUAL, Type.getType(field.desc).getInternalName(), "getPath", PATH, false));
        leave(c, draw, path, SEEN, IFNE);
        only(wait, LOADING);
    }

    /** At the start of a method: what the words say is asked, and it ends there unless the answer lets it go on. */
    private static void leave(ClassNode c, MethodNode m, InsnList words, String question, int goesOn) {
        LabelNode theirs = new LabelNode();
        words.add(new MethodInsnNode(INVOKESTATIC, c.name, question, "(" + TEXT + ")Z", false));
        words.add(new JumpInsnNode(goesOn, theirs));
        words.add(new InsnNode(RETURN));
        words.add(theirs);
        words.add(new FrameNode(F_SAME, 0, null, 0, null));
        m.instructions.insert(words);
        m.maxStack = Math.max(m.maxStack, 2);
    }

    /** Lunar ends the game when its main menu stays empty for some seconds. With ours over it, that is how it should be. */
    private static void unchecking(ClassNode c) {
        only(one("where it looks", blank(c)), BLANK);
    }

    private static final String BLANK = " main menu stayed blank", LEAVING = "gui.smartDisconnect";

    /** Lunar holds the leaving of a world back and asks in a window of its own, when its setting "Smart disconnect" is on or friends play in the world. Now it is just left. */
    private static void unasked(ClassNode c) {
        only(one("where it asks", c.methods.stream().filter(m -> ldc(m, LEAVING) != null).toList()), LEAVING);
    }

    /** Nothing is left of a method but the words it is found by, for the next run. */
    private static void only(MethodNode m, String words) {
        nothing(m);
        m.instructions.clear();
        m.visitLdcInsn(words);
        m.visitInsn(POP);
        m.visitInsn(RETURN);
        m.maxStack = 1;
    }

    private static List<MethodNode> blank(ClassNode c) {
        List<MethodNode> found = new ArrayList<>();
        for (MethodNode m : c.methods)
            for (AbstractInsnNode i : m.instructions) if (i instanceof LdcInsnNode word && word.cst instanceof String text && text.endsWith(BLANK)) { found.add(m); break; }
        return found;
    }

    /** Its messages in the corner, about friends, cosmetics, the store and news: none is added to the list, and those that would play a sound end at once. */
    private static void silent(ClassNode c) {
        List<MethodNode> adds = new ArrayList<>();
        for (MethodNode m : c.methods) {
            Type[] given = Type.getArgumentTypes(m.desc);
            if ((m.access & ACC_STATIC) == 0 && given.length == 1 && given[0].getSort() == Type.OBJECT && given[0].equals(Type.getReturnType(m.desc))) adds.add(m);
        }
        MethodNode add = one("where one is added", adds);
        Set<String> sounds = new HashSet<>();
        for (MethodNode m : c.methods) if (m.name.equals("<clinit>")) for (AbstractInsnNode i : m.instructions) if (i instanceof LdcInsnNode word && "sound/friend_message.ogg".equals(word.cst)) {
            AbstractInsnNode next = i;
            while (next != null && next.getOpcode() != PUTSTATIC) next = next.getNext();
            if (next instanceof FieldInsnNode field) sounds.add(field.name);
        }
        for (MethodNode m : c.methods) if (!m.name.startsWith("<") && m.desc.endsWith(")V") && java.util.stream.StreamSupport.stream(m.instructions.spliterator(), false).anyMatch(i -> i instanceof FieldInsnNode field && field.getOpcode() == GETSTATIC && sounds.contains(field.name))) nothing(m);
        add.instructions.clear();
        add.tryCatchBlocks.clear();
        if (add.localVariables != null) add.localVariables.clear();
        add.visitVarInsn(ALOAD, 1);
        add.visitInsn(ARETURN);
        add.maxStack = 1;
    }

    private static final String SWITCHES = "We are attempt to switch to the current loaded profile.", PROFILES = "atw.profiles";

    /** Our Profiles page works on Lunar's own list, which is left under a name of ours: list, use, drop and save, whatever they are called in this build. */
    private static void profiles(ClassNode c) {
        MethodNode use = null, make = null;
        List<MethodNode> lists = new ArrayList<>(), drops = new ArrayList<>(), saves = new ArrayList<>(), adds = new ArrayList<>();
        for (MethodNode m : c.methods) {
            if (ldc(m, SWITCHES) != null) use = m;
            if (m.name.equals("<init>") && m.desc.equals("()V")) make = m;
        }
        for (MethodNode m : c.methods) {
            if ((m.access & (ACC_PUBLIC | ACC_STATIC)) != ACC_PUBLIC) continue;
            if (m.desc.equals("()Ljava/util/List;")) lists.add(m);
            if (m.desc.equals(use.desc) && calls(m, "deleteDirectory")) drops.add(m);
            if (m.desc.equals(use.desc) && calls(m, "anyMatch") && calls(m, "add")) adds.add(m);
            if (m.desc.equals("()V") && ldc(m, "Couldn't save to file [%s]") != null) saves.add(m);
        }
        if (make == null || Type.getArgumentTypes(use.desc).length != 1) throw new Missing("how one is used");
        String profile = Type.getArgumentTypes(use.desc)[0].getInternalName();
        MethodNode[] theirs = {one("the list", lists), use, one("how one is deleted", drops), one("how one is added", adds), one("how they are saved", saves)};
        String[] ours = {"atw$list", "atw$use", "atw$drop", "atw$add", "atw$save"};
        for (int i = 0; i < ours.length; i++) {
            boolean one = i > 0 && i < 4;
            MethodNode m = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC, ours[i], i == 0 ? "()Ljava/util/List;" : one ? "(Ljava/lang/Object;)V" : "()V", null, null);
            m.visitVarInsn(ALOAD, 0);
            if (one) {
                m.visitVarInsn(ALOAD, 1);
                m.visitTypeInsn(CHECKCAST, profile);
            }
            m.visitMethodInsn(INVOKEVIRTUAL, c.name, theirs[i].name, theirs[i].desc, false);
            m.visitInsn(i == 0 ? ARETURN : RETURN);
            c.methods.add(m);
        }
        for (AbstractInsnNode end : make.instructions.toArray()) if (end.getOpcode() == RETURN) {
            InsnList put = new InsnList();
            put.add(new MethodInsnNode(INVOKESTATIC, "java/lang/System", "getProperties", "()Ljava/util/Properties;", false));
            put.add(new LdcInsnNode(PROFILES));
            put.add(new VarInsnNode(ALOAD, 0));
            put.add(new MethodInsnNode(INVOKEVIRTUAL, "java/util/Properties", "put", "(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;", false));
            put.add(new InsnNode(POP));
            make.instructions.insertBefore(end, put);
        }
    }

    /** What silent() leaves. */
    private static boolean gives(MethodNode m) {
        return m.instructions.size() == 2 && m.instructions.getFirst().getOpcode() == ALOAD && m.instructions.getLast().getOpcode() == ARETURN;
    }

    private static final String MAP = "atw.map", OURS = "atw$ours", ASK = "atw$ask", WIDE = "atw$wide", FUNCTION = "java/util/function/Function";

    /** Lunar's minimap becomes the one our map is drawn in (link/LunarMap.java), so it is on in a profile that says nothing about it. */
    private static void mapped(ClassNode c) {
        List<MethodInsnNode> parents = new ArrayList<>();
        MethodNode make = null;
        for (MethodNode m : c.methods)
            if (m.name.equals("<init>") && m.desc.equals("()V")) {
                make = m;
                for (AbstractInsnNode i : m.instructions) if (i instanceof MethodInsnNode call && call.owner.equals(c.superName) && call.name.equals("<init>") && call.desc.equals("(Z)V")) parents.add(call);
            }
        MethodInsnNode parent = one("whether it starts switched on", parents);
        AbstractInsnNode off = before(parent);
        if (off.getOpcode() != ICONST_0) throw new Missing("that it starts switched off");
        make.instructions.set(off, new InsnNode(ICONST_1));
        // Our map asks for this before it relies on the changes here.
        InsnList told = new InsnList();
        told.add(new LdcInsnNode(MAP + ".lunar"));
        told.add(new LdcInsnNode("true"));
        told.add(new MethodInsnNode(INVOKESTATIC, "java/lang/System", "setProperty", "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;", false));
        told.add(new InsnNode(POP));
        make.instructions.insert(parent, told);
    }

    /** static boolean atw$ours(): whether our map has left a function under its name. Nothing of ours can be named here, because Lunar's classes do not see the mod's. */
    private static void ours(ClassNode c) {
        MethodNode m = new MethodNode(ACC_PRIVATE | ACC_STATIC | ACC_SYNTHETIC, OURS, "()Z", null, null);
        m.visitMethodInsn(INVOKESTATIC, "java/lang/System", "getProperties", "()Ljava/util/Properties;", false);
        m.visitLdcInsn(MAP);
        m.visitMethodInsn(INVOKEVIRTUAL, "java/util/Properties", "get", "(Ljava/lang/Object;)Ljava/lang/Object;", false);
        m.visitTypeInsn(INSTANCEOF, FUNCTION);
        m.visitInsn(IRETURN);
        c.methods.add(m);
    }

    /** The first lines of a method that ends right there while our map works. result is what it answers then, or -1 for nothing. */
    private static void unless(ClassNode c, MethodNode m, int result) {
        org.objectweb.asm.tree.LabelNode theirs = new org.objectweb.asm.tree.LabelNode();
        InsnList first = new InsnList();
        first.add(new MethodInsnNode(INVOKESTATIC, c.name, OURS, "()Z", false));
        first.add(new org.objectweb.asm.tree.JumpInsnNode(IFEQ, theirs));
        if (result >= 0) first.add(new InsnNode(result));
        first.add(new InsnNode(result >= 0 ? IRETURN : RETURN));
        first.add(theirs);
        first.add(new org.objectweb.asm.tree.FrameNode(F_SAME, 0, null, 0, null));
        m.instructions.insert(first);
    }

    /**
     * Its place on the screen: our map hears of every frame, where it is (left, top, in units of its own scale), whether that is the HUD editor,
     * and how wide Lunar takes the screen to be, which says how large its units are. It answers with the size it takes up, or with nothing when Lunar should draw its own.
     */
    private static void drawn(ClassNode c, Jar jar) {
        List<MethodNode> draws = new ArrayList<>(), keeps = new ArrayList<>();
        for (MethodNode m : c.methods) {
            if ((m.access & (ACC_STATIC | ACC_PUBLIC)) != ACC_PUBLIC) continue;
            if (m.desc.endsWith(";FFZ)V") && Type.getArgumentTypes(m.desc).length == 4) draws.add(m);
            if (m.desc.equals("()Z")) keeps.add(m);
        }
        MethodNode draw = one("where it is drawn", draws);
        MethodInsnNode size = null;
        for (AbstractInsnNode i : draw.instructions) if (size == null && i instanceof MethodInsnNode call && call.getOpcode() == INVOKEVIRTUAL && call.owner.equals(c.name) && call.desc.equals("(FF)V")) size = call;
        if (size == null) throw new Missing("where it says its size");
        placed(c, jar.load(c.superName));
        ours(c);
        MethodNode ask = new MethodNode(ACC_PRIVATE | ACC_STATIC | ACC_SYNTHETIC, ASK, "([Ljava/lang/Object;)[F", null, null);
        ask.visitMethodInsn(INVOKESTATIC, "java/lang/System", "getProperties", "()Ljava/util/Properties;", false);
        ask.visitLdcInsn(MAP);
        ask.visitMethodInsn(INVOKEVIRTUAL, "java/util/Properties", "get", "(Ljava/lang/Object;)Ljava/lang/Object;", false);
        ask.visitTypeInsn(CHECKCAST, FUNCTION);
        ask.visitVarInsn(ALOAD, 0);
        ask.visitMethodInsn(INVOKEINTERFACE, FUNCTION, "apply", "(Ljava/lang/Object;)Ljava/lang/Object;", true);
        ask.visitTypeInsn(CHECKCAST, "[F");
        ask.visitInsn(ARETURN);
        c.methods.add(ask);
        // Whether Lunar may keep a picture of it for some frames. Ours moves in each.
        unless(c, one("whether its picture is kept", keeps), ICONST_0);
        int answer = draw.maxLocals;
        org.objectweb.asm.tree.LabelNode theirs = new org.objectweb.asm.tree.LabelNode();
        InsnList first = new InsnList();
        first.add(new MethodInsnNode(INVOKESTATIC, c.name, OURS, "()Z", false));
        first.add(new org.objectweb.asm.tree.JumpInsnNode(IFEQ, theirs));
        first.add(new InsnNode(ICONST_5));
        first.add(new TypeInsnNode(ANEWARRAY, "java/lang/Object"));
        for (int i = 0; i < 5; i++) {
            first.add(new InsnNode(DUP));
            first.add(new InsnNode(ICONST_0 + i));
            if (i == 0) first.add(new VarInsnNode(ALOAD, 0));
            else if (i == 4) {
                first.add(new VarInsnNode(ALOAD, 0));
                first.add(new FieldInsnNode(GETFIELD, c.name, WIDE, "D"));
                first.add(new MethodInsnNode(INVOKESTATIC, "java/lang/Double", "valueOf", "(D)Ljava/lang/Double;", false));
            } else {
                first.add(new VarInsnNode(i == 3 ? ILOAD : FLOAD, i + 1));
                String box = i == 3 ? "Boolean" : "Float";
                first.add(new MethodInsnNode(INVOKESTATIC, "java/lang/" + box, "valueOf", "(" + (i == 3 ? "Z" : "F") + ")Ljava/lang/" + box + ";", false));
            }
            first.add(new InsnNode(AASTORE));
        }
        first.add(new MethodInsnNode(INVOKESTATIC, c.name, ASK, ask.desc, false));
        first.add(new VarInsnNode(ASTORE, answer));
        first.add(new VarInsnNode(ALOAD, answer));
        first.add(new org.objectweb.asm.tree.JumpInsnNode(IFNULL, theirs));
        first.add(new VarInsnNode(ALOAD, 0));
        for (int i = 0; i < 2; i++) {
            first.add(new VarInsnNode(ALOAD, answer));
            first.add(new InsnNode(ICONST_0 + i));
            first.add(new InsnNode(FALOAD));
        }
        first.add(size.clone(Map.of()));
        first.add(new InsnNode(RETURN));
        first.add(theirs);
        first.add(new org.objectweb.asm.tree.FrameNode(F_SAME, 0, null, 0, null));
        draw.instructions.insert(first);
    }

    /** Before each frame its parent is given the screen and asks for its width, then its height. Ours keeps the width on the way. */
    private static void placed(ClassNode c, ClassNode parent) {
        List<MethodInsnNode> found = new ArrayList<>();
        MethodNode place = null;
        if (parent != null) for (MethodNode m : parent.methods) {
            Type[] given = Type.getArgumentTypes(m.desc);
            if ((m.access & (ACC_STATIC | ACC_ABSTRACT)) != 0 || !m.desc.endsWith(")V") || given.length != 1 || given[0].getSort() != Type.OBJECT) continue;
            List<MethodInsnNode> asks = new ArrayList<>();
            for (AbstractInsnNode i : m.instructions) if (i instanceof MethodInsnNode call && call.owner.equals(given[0].getInternalName()) && call.desc.equals("()D")) asks.add(call);
            if (asks.size() != 2) continue;
            found.add(asks.get(0));
            place = m;
        }
        MethodInsnNode wide = one("where it is given the screen", found);
        c.fields.add(new FieldNode(ACC_PRIVATE | ACC_SYNTHETIC, WIDE, "D", null, null));
        MethodNode ours = new MethodNode(ACC_PUBLIC, place.name, place.desc, null, null);
        ours.visitVarInsn(ALOAD, 0);
        ours.visitVarInsn(ALOAD, 1);
        ours.instructions.add(wide.clone(Map.of()));
        ours.visitFieldInsn(PUTFIELD, c.name, WIDE, "D");
        ours.visitVarInsn(ALOAD, 0);
        ours.visitVarInsn(ALOAD, 1);
        ours.visitMethodInsn(INVOKESPECIAL, c.superName, place.name, place.desc, false);
        ours.visitInsn(RETURN);
        c.methods.add(ours);
    }

    /** What it does with every chunk and every frame: reading blocks, sending pictures of them, writing them to the disk. */
    private static void collected(ClassNode c) {
        List<MethodNode> found = new ArrayList<>();
        for (MethodNode m : c.methods) {
            if ((m.access & (ACC_STATIC | ACC_PUBLIC)) != ACC_PUBLIC || m.name.equals("<init>") || m.name.equals("clear")) continue;
            if (m.desc.equals("()V") || m.desc.equals("(II)V") || m.desc.equals("(IIZ)V") || m.desc.startsWith("(L") && m.desc.endsWith(";)V") && Type.getArgumentTypes(m.desc).length == 1) found.add(m);
        }
        // Set up, start again, a chunk came, one left, send, move, another size.
        if (found.size() != 7) throw new Missing("the seven things it does, found " + found.size());
        ours(c);
        for (MethodNode m : found) unless(c, m, -1);
    }

    /**
     * Lunar has lists of Minecraft's items, enchantments and so on, and looks for each entry in the game at every start; it sets up all of Minecraft's world
     * generation for that. One that is missing ends the start, so where the game starts at all the check has nothing to say. The constructor:
     * fill(entries), find all, compare all, rule out(rule), say what is new. Without a rule only the first is needed.
     */
    private static void unchecked(ClassNode c) {
        MethodNode make = catalog(c);
        List<MethodInsnNode> steps = steps(c, make);
        org.objectweb.asm.tree.LabelNode end = new org.objectweb.asm.tree.LabelNode();
        int rule = 0;
        AbstractInsnNode given = before(steps.get(3));
        if (given instanceof VarInsnNode var && var.getOpcode() == ALOAD) rule = var.var;
        if (rule == 0 || !(before(steps.get(1)) instanceof VarInsnNode builder)) throw new Missing("its rule");
        InsnList skip = new InsnList();
        skip.add(new VarInsnNode(ALOAD, rule));
        skip.add(new org.objectweb.asm.tree.JumpInsnNode(IFNULL, end));
        make.instructions.insertBefore(builder, skip);
        List<Object> known = new ArrayList<>(List.of(c.name));
        for (Type type : Type.getArgumentTypes(make.desc)) known.add(type.getSort() == Type.INT ? (Object) INTEGER : type.getInternalName());
        known.add(steps.get(0).owner);
        if (builder.var != known.size() - 1) throw new Missing("where its builder is kept");
        InsnList after = new InsnList();
        after.add(end);
        after.add(new org.objectweb.asm.tree.FrameNode(F_FULL, known.size(), known.toArray(), 0, null));
        make.instructions.insert(steps.get(4), after);
    }

    private static MethodNode catalog(ClassNode c) {
        MethodNode found = null;
        for (MethodNode m : c.methods) if (m.name.equals("<init>") && steps(c, m).stream().map(call -> Type.getArgumentTypes(call.desc).length).toList().equals(List.of(1, 0, 0, 1, 0)) && steps(c, m).get(0).desc.equals("(Ljava/util/Collection;)V")) found = m;
        return found;
    }

    private static List<MethodInsnNode> steps(ClassNode c, MethodNode m) {
        List<MethodInsnNode> steps = new ArrayList<>();
        for (AbstractInsnNode i : m.instructions) if (i instanceof MethodInsnNode call && call.getOpcode() == INVOKEVIRTUAL && call.owner.startsWith(c.name + "$") && call.desc.endsWith(")V")) steps.add(call);
        return steps;
    }

    /**
     * When a page of Lunar's opens outside of a world, it makes a small world with a player for its pictures. Its main menu opens once while the game starts,
     * under ours, where nobody sees it. Whoever opens it later gets the player then.
     */
    private static void later(ClassNode c) {
        MethodInsnNode prepare = greets(c);
        AbstractInsnNode end = prepare.getNext();
        while (end != null && !(end instanceof org.objectweb.asm.tree.LabelNode)) end = end.getNext();
        MethodNode open = c.methods.stream().filter(m -> m.instructions.contains(prepare)).findFirst().orElseThrow();
        for (AbstractInsnNode i : open.instructions)
            if (i instanceof org.objectweb.asm.tree.JumpInsnNode jump && jump.getOpcode() == IFNULL && jump.label == end) {
                InsnList ask = new InsnList();
                ask.add(new LdcInsnNode(STARTING));
                ask.add(new MethodInsnNode(INVOKESTATIC, "java/lang/Boolean", "getBoolean", "(Ljava/lang/String;)Z", false));
                ask.add(new org.objectweb.asm.tree.JumpInsnNode(IFNE, jump.label));
                open.instructions.insert(jump, ask);
                return;
            }
        throw new Missing("whether there is a page");
    }

    /** Every tick Lunar makes that player older, and makes it first if there is none, even with nothing on its pages that shows it. */
    private static void ageless(ClassNode c) {
        MethodNode tick = ages(c);
        FieldInsnNode shown = null;
        for (AbstractInsnNode i : tick.instructions) if (shown == null && i instanceof FieldInsnNode field && field.getOpcode() == GETFIELD && field.owner.equals(c.name) && field.desc.equals(SHOWN)) shown = field;
        AbstractInsnNode first = tick.instructions.getFirst();
        while (first != null && first.getOpcode() != IFNULL) first = first.getNext();
        if (shown == null || first == null) throw new Missing("what is shown");
        InsnList ask = new InsnList();
        ask.add(new VarInsnNode(ALOAD, 0));
        ask.add(new FieldInsnNode(GETFIELD, c.name, shown.name, SHOWN));
        ask.add(new MethodInsnNode(INVOKEVIRTUAL, "java/util/concurrent/ConcurrentHashMap", "isEmpty", "()Z", false));
        ask.add(new org.objectweb.asm.tree.JumpInsnNode(IFNE, ((org.objectweb.asm.tree.JumpInsnNode) first).label));
        tick.instructions.insert(ask);
    }

    private static final String SHOWN = "Ljava/util/concurrent/ConcurrentHashMap;";

    private static MethodNode ages(ClassNode c) {
        for (MethodNode m : c.methods) if ((m.access & ACC_STATIC) == 0 && m.desc.endsWith(";)V") && calls(m, "incrementTicksExisted") && calls(m, "values") && c.fields.stream().anyMatch(f -> f.desc.equals(SHOWN))) return m;
        return null;
    }

    private static final String STARTING = "atw.lunar.starting";

    private static MethodInsnNode greets(ClassNode c) {
        for (MethodNode m : c.methods) if (m.name.equals("initGui") && m.desc.equals("()V") && calls(m, "bridge$getWorld")) for (AbstractInsnNode i : m.instructions) if (i instanceof MethodInsnNode call && call.name.equals("bridge$prepare")) return call;
        return null;
    }

    /** LUNAR and CLIENT are drawn as two words there, and Brand knows the class that does it only by a name that is another one in each version of Lunar. */
    private static void named(ClassNode c) {
        List<LdcInsnNode> words = new ArrayList<>();
        for (MethodNode m : c.methods) if (ldc(m, "CLIENT") != null) for (AbstractInsnNode i : m.instructions) if (i instanceof LdcInsnNode word && "LUNAR".equals(word.cst)) words.add(word);
        if (words.isEmpty()) throw new Missing("LUNAR next to CLIENT");
        for (LdcInsnNode word : words) word.cst = "ATW";
    }

    /** The list of pinned servers stays empty: the one method that puts something into its parent's map does nothing. */
    private static void servers(ClassNode c) {
        List<MethodNode> found = new ArrayList<>();
        for (MethodNode m : c.methods) {
            if ((m.access & (ACC_STATIC | ACC_SYNTHETIC)) != 0 || !m.desc.endsWith(")V") || Type.getArgumentTypes(m.desc).length != 1) continue;
            boolean parent = false, puts = false;
            for (AbstractInsnNode i : m.instructions) {
                if (!(i instanceof MethodInsnNode call)) continue;
                parent |= call.getOpcode() == INVOKESPECIAL && call.owner.equals(c.superName) && call.desc.equals("()Ljava/util/Map;");
                puts |= call.owner.equals("java/util/Map") && call.name.equals("put");
            }
            if (parent && puts || empty(m)) found.add(m);
        }
        nothing(one("adding a server", found));
    }

    /** What servers() leaves. */
    private static boolean empty(MethodNode m) {
        return m.instructions.size() == 2 && m.instructions.getFirst().getOpcode() == NOP;
    }

    private static void plugins(ClassNode c) {
        String type = "org/spongepowered/asm/mixin/extensibility/IMixinConfigPlugin";
        around(c, type, "onLoad", "(Ljava/lang/String;)V", false, "loads", "(Ljava/lang/Object;Ljava/lang/String;)V", 1);
        around(c, type, "getMixins", "()Ljava/util/List;", true, "mixins", "(Ljava/util/List;Ljava/lang/Object;)Ljava/util/List;", 0);
        around(c, type, "shouldApplyMixin", "(Ljava/lang/String;Ljava/lang/String;)Z", true, "applies", "(ZLjava/lang/Object;Ljava/lang/String;Ljava/lang/String;)Z", 2);
    }

    /** Tells ours of a call: its result, if there is one, then the plugin and the words it was given. */
    private static void around(ClassNode c, String owner, String name, String desc, boolean after, String ours, String oursDesc, int words) {
        List<MethodInsnNode> found = new ArrayList<>();
        MethodNode in = null;
        for (MethodNode m : c.methods)
            for (AbstractInsnNode i : m.instructions)
                if (i instanceof MethodInsnNode call && call.owner.equals(owner) && call.name.equals(name) && call.desc.equals(desc)) {
                    found.add(call);
                    in = m;
                }
        MethodInsnNode call = one(name, found);
        if (!in.name.equals(name) || !in.desc.equals(desc)) throw new Missing(name + " in a method of the same name");
        String field = c.fields.stream().filter(f -> f.desc.equals("L" + owner + ";")).findFirst().orElseThrow(() -> new Missing("the plugin")).name;
        InsnList list = new InsnList();
        list.add(new VarInsnNode(ALOAD, 0));
        list.add(new FieldInsnNode(GETFIELD, c.name, field, "L" + owner + ";"));
        for (int i = 1; i <= words; i++) list.add(new VarInsnNode(ALOAD, i));
        list.add(call(ours, oursDesc));
        if (oursDesc.endsWith("Ljava/util/List;")) list.add(new org.objectweb.asm.tree.TypeInsnNode(CHECKCAST, "java/util/List"));
        if (after) in.instructions.insert(call, list);
        else in.instructions.insertBefore(first(call), list);
    }

    /** The start of "plugin.onLoad(word)": the field is read just before the word. */
    private static AbstractInsnNode first(MethodInsnNode call) {
        AbstractInsnNode i = call;
        while (i != null && i.getOpcode() != GETFIELD) i = i.getPrevious();
        if (i == null || i.getPrevious() == null) throw new Missing("the plugin before " + call.name);
        return i.getPrevious();
    }

    // ---- finding

    static final class Missing extends RuntimeException {
        Missing(String what) {
            super(what);
        }
    }

    private static MethodInsnNode call(String name, String desc) {
        return new MethodInsnNode(INVOKESTATIC, CACHE, name, desc, false);
    }

    private static <T> T one(String what, List<T> found) {
        if (found.size() != 1) throw new Missing(what + ", found " + found.size() + " times");
        return found.get(0);
    }

    private static LdcInsnNode ldc(MethodNode m, String text) {
        for (AbstractInsnNode i : m.instructions) if (i instanceof LdcInsnNode constant && text.equals(constant.cst)) return constant;
        return null;
    }

    private static boolean says(ClassNode c, String text) {
        for (MethodNode m : c.methods) if (ldc(m, text) != null) return true;
        return false;
    }

    /** What version() leaves. Other places say "ATW Client" too, but none has our number. */
    private static boolean cut(ClassNode c) {
        return recipe(c, VERSION) && says(c, NUMBER);
    }

    private static boolean recipe(ClassNode c, String text) {
        for (MethodNode m : c.methods)
            for (AbstractInsnNode i : m.instructions)
                if (i instanceof InvokeDynamicInsnNode joined && joined.bsmArgs.length == 1 && text.equals(joined.bsmArgs[0])) return true;
        return false;
    }

    private static List<MethodInsnNode> calls(ClassNode c, String name) {
        List<MethodInsnNode> found = new ArrayList<>();
        for (MethodNode m : c.methods)
            for (AbstractInsnNode i : m.instructions)
                if (i instanceof MethodInsnNode call && call.getOpcode() == INVOKESTATIC && call.name.equals(name)) found.add(call);
        return found;
    }

    static boolean ours(byte[] type) {
        String text = new String(type, java.nio.charset.StandardCharsets.ISO_8859_1);
        return text.contains(CACHE) || text.contains(CLASSIC) || text.contains(MODELS);
    }

    // ---- jars

    static ClassNode read(byte[] type) {
        ClassNode c = new ClassNode();
        new ClassReader(type).accept(c, 0);
        return c;
    }

    static byte[] write(ClassNode c) {
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        c.accept(writer);
        return writer.toByteArray();
    }

    /** Writes a new jar next to the old one, only if something in it changes. */
    private static void patch(Path jar, List<Change> changes, Map<String, byte[]> added, Map<Path, Path> ready) throws IOException {
        if (!Files.isRegularFile(jar)) throw new SystemError("Lunar's file is missing: " + jar);
        Map<String, byte[]> next = new LinkedHashMap<>();
        Path part = jar.resolveSibling(jar.getFileName() + ".part");
        try (ZipFile from = new ZipFile(jar.toFile())) {
            List<String> done = new ArrayList<>();
            Jar others = name -> {
                ZipEntry entry = from.getEntry(name + ".class");
                try {
                    return entry == null ? null : read(from.getInputStream(entry).readAllBytes());
                } catch (IOException broken) {
                    throw new java.io.UncheckedIOException(broken);
                }
            };
            for (Enumeration<? extends ZipEntry> all = from.entries(); all.hasMoreElements();) {
                ZipEntry entry = all.nextElement();
                if (!entry.getName().endsWith(".class") || !(entry.getName().startsWith("com/moonsworth/") || entry.getName().startsWith("org/spongepowered/") || entry.getName().startsWith("mchorse/") || entry.getName().startsWith("software/bernie/"))) continue;
                byte[] type = from.getInputStream(entry).readAllBytes();
                ClassNode c = null;
                for (Change change : changes) {
                    if (c == null) c = read(type);
                    if (!change.where.test(c) && !marked(c, change.name)) continue;
                    if (done.contains(change.name)) throw new SystemError(jar, change.name + " is there twice");
                    done.add(change.name);
                    if (ours(type) || there(c, change.name)) continue;
                    try {
                        change.what.accept(c, others);
                    } catch (Missing missing) {
                        throw new SystemError(jar, change.name + ": cannot find " + missing.getMessage());
                    }
                    next.put(entry.getName(), write(c));
                }
            }
            for (Change change : changes) if (!done.contains(change.name)) throw new SystemError(jar, "cannot find " + change.name);
            for (Map.Entry<String, byte[]> entry : added.entrySet()) {
                ZipEntry old = from.getEntry(entry.getKey());
                if (old == null || !java.util.Arrays.equals(from.getInputStream(old).readAllBytes(), entry.getValue())) next.put(entry.getKey(), entry.getValue());
            }
            if (next.isEmpty()) {
                System.out.println("Lunar changes: already in " + jar.getFileName());
                return;
            }
            ready.put(jar, part);
            new PackedJar(jar).write(part, next);
        }
        System.out.println("Lunar changes: " + changes.stream().map(Change::name).reduce((a, b) -> a + ", " + b).orElse("") + " in " + jar.getFileName());
    }

    /** A changed class no longer says what it was found by. Only the limit is such a place. */
    private static boolean marked(ClassNode c, String change) {
        return change.equals("the limit of the class cache") && calls(c, "level").stream().anyMatch(call -> call.owner.equals(CACHE));
    }

    /** For the changes that call nothing of ours. */
    private static boolean there(ClassNode c, String change) {
        if (change.equals("the switch of the class cache")) return says(c, SWITCH);
        if (change.equals("the name of the class cache")) return c.methods.stream().noneMatch(m -> calls(m, "hash") && m.name.equals("hash")) && c.methods.stream().anyMatch(m -> calls(m, "toHexString") && calls(m, "hashCode"));
        if (change.equals("the mixin stages")) return (stage(c).access & ACC_PUBLIC) != 0;
        if (change.equals("the switch of Lunar's minimap")) return says(c, MAP + ".lunar");
        if (change.endsWith(" of Lunar's minimap")) return c.methods.stream().anyMatch(m -> m.name.equals(OURS));
        if (change.equals("the player of Lunar's menu")) return says(c, STARTING);
        if (change.equals("the age of that player")) return calls(ages(c), "isEmpty");
        if (change.equals("the check of Lunar's own lists")) return java.util.stream.StreamSupport.stream(catalog(c).instructions.spliterator(), false).anyMatch(i -> i.getOpcode() == IFNULL);
        if (change.equals("the colors of the HUD editor")) return paints(c, LINE);
        if (change.equals("who gets the clicks")) return c.methods.stream().anyMatch(m -> m.desc.equals("()Z") && ldc(m, HOME) != null);
        if (change.equals("the pages Lunar can open") || change.equals("the opening of Lunar's pages")) return c.methods.stream().anyMatch(m -> m.name.equals(CLOSED));
        if (change.equals("the picture of Lunar's pages")) return c.methods.stream().anyMatch(m -> m.name.equals(SEEN));
        if (change.equals("Lunar's profiles")) return says(c, PROFILES);
        if (change.equals("the check for a blank menu")) return blank(c).stream().allMatch(m -> m.instructions.size() == 3);
        if (change.equals("the messages Lunar shows")) return c.methods.stream().anyMatch(Patch::gives);
        if (change.equals("the name in the HUD editor")) return !says(c, "LUNAR");
        if (change.equals("the middle of the HUD editor")) return c.methods.stream().anyMatch(m -> m.name.equals(MIDDLE));
        return change.equals("the version line") && (cut(c) || says(c, CORNER)) || (change.equals("the servers Lunar adds") || change.equals("the second log file")) && c.methods.stream().anyMatch(Patch::empty);
    }

    static final class SystemError extends IOException {
        SystemError(String what) {
            super(what);
        }

        SystemError(Path jar, String what) {
            super("Lunar has changed, so ATW cannot be put into " + jar.getFileName() + ": " + what);
        }
    }
}
