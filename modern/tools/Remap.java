import java.nio.file.*;
import java.util.*;

import net.fabricmc.mappingio.*;
import net.fabricmc.mappingio.adapter.*;
import net.fabricmc.mappingio.format.*;
import net.fabricmc.mappingio.tree.*;
import net.fabricmc.tinyremapper.*;
import net.fabricmc.tinyremapper.extension.mixin.MixinExtension;

/**
 * Names for versions before 26.1, which Mojang ships obfuscated.
 *
 * <pre>
 * named CLIENT.jar client.txt INTERMEDIARY.jar OUT_DIR   the game in Mojang's names, to compile against
 * mod   IN.jar OUT.jar DIR LIBRARY...                    our jar in Fabric's names, which Lunar loads
 * </pre>
 */
public class Remap {
    public static void main(String[] a) throws Exception {
        if (a[0].equals("named")) named(Path.of(a[1]), Path.of(a[2]), Path.of(a[3]), Path.of(a[4]));
        else mod(Path.of(a[1]), Path.of(a[2]), Path.of(a[3]), Arrays.copyOfRange(a, 4, a.length));
        System.exit(0);
    }

    private static void named(Path client, Path mojang, Path intermediary, Path out) throws Exception {
        MemoryMappingTree tree = new MemoryMappingTree();
        try (FileSystem zip = FileSystems.newFileSystem(intermediary)) {
            MappingReader.read(zip.getPath("mappings/mappings.tiny"), tree);
        }
        // Mojang's file goes from readable to obfuscated names, so it is turned round before merging.
        MemoryMappingTree names = new MemoryMappingTree();
        MappingReader.read(mojang, MappingFormat.PROGUARD_FILE,
                new MappingNsRenamer(names, Map.of("source", "named", "target", "official")));
        names.accept(new MappingSourceNsSwitch(tree, "official"));
        try (MappingWriter writer = MappingWriter.create(out.resolve("mappings.tiny"), MappingFormat.TINY_2_FILE)) {
            tree.accept(writer);
        }
        run(client, out.resolve("named.jar"), out.resolve("mappings.tiny"), "official", "named", false);
    }

    private static void mod(Path in, Path out, Path dir, String[] libraries) throws Exception {
        List<Path> classpath = new ArrayList<>(List.of(dir.resolve("named.jar")));
        for (String library : libraries) classpath.add(Path.of(library));
        run(in, out, dir.resolve("mappings.tiny"), "named", "intermediary", true, classpath.toArray(new Path[0]));
    }

    private static void run(Path in, Path out, Path mappings, String from, String to, boolean mixins, Path... classpath) throws Exception {
        Files.deleteIfExists(out);
        TinyRemapper.Builder builder = TinyRemapper.newRemapper()
                .withMappings(TinyUtils.createTinyMappingProvider(mappings, from, to))
                .renameInvalidLocals(true).rebuildSourceFilenames(true).ignoreConflicts(true).threads(4);
        if (mixins) builder.extension(new MixinExtension());
        TinyRemapper remapper = builder.build();
        try (OutputConsumerPath consumer = new OutputConsumerPath.Builder(out).build()) {
            if (mixins) consumer.addNonClassFiles(in);
            remapper.readInputs(in);
            remapper.readClassPath(classpath);
            remapper.apply(consumer);
        } finally {
            remapper.finish();
        }
    }
}
