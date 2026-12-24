package com.atw.start;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * What is left to do on the player's computer after a version was downloaded. The launcher
 * (src/core/versions/versioninstaller.cpp) runs it with the package's own Java and puts the results in place.
 *
 * java -cp ATW-start.jar com.atw.start.Setup JOBS
 *
 * JOBS is a text file with one job per line and tabs between its words. Paths are relative to the working folder.
 *   unpack FOLDER STRIP ZIP...   all files of the archives, without the first STRIP folders of their names
 *   page FOLDER                  Lunar's menu page there gets our script in front of its own
 *   brand FROM TO                a jar of Lunar's with ATW's logo and name
 *   copy FROM TO                 for a jar that keeps its name but gets our calls
 *   patch FOLDER                 our calls in the jars there (Patch)
 * Jars to brand are worked on side by side, everything else in order.
 */
public final class Setup {
    private Setup() {}

    public static void main(String[] args) {
        try {
            List<Callable<Void>> brands = new ArrayList<>();
            for (String line : Files.readAllLines(Path.of(args[0]), StandardCharsets.UTF_8)) {
                String[] job = line.split("\t");
                if (job[0].equals("brand")) {
                    brands.add(() -> {
                        Brand.jar(Path.of(job[1]), Path.of(job[2]));
                        return null;
                    });
                    continue;
                }
                together(brands);
                switch (job[0]) {
                    case "unpack" -> {
                        for (int i = 3; i < job.length; i++) unpack(Path.of(job[i]), Path.of(job[1]), Integer.parseInt(job[2]));
                    }
                    case "copy" -> Files.copy(Path.of(job[1]), Path.of(job[2]), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    case "page" -> page(Path.of(job[1]).resolve("index.html"));
                    case "patch" -> Patch.run(job[1]);
                    default -> throw new IOException("Unknown job: " + job[0]);
                }
            }
            together(brands);
        } catch (IOException | RuntimeException failed) {
            System.err.println(failed instanceof IOException && failed.getMessage() != null ? failed.getMessage() : failed.toString());
            System.exit(1);
        }
    }

    private static void together(List<Callable<Void>> jobs) throws IOException {
        if (jobs.isEmpty()) return;
        ExecutorService pool = Executors.newFixedThreadPool(jobs.size());
        try {
            for (Future<Void> done : pool.invokeAll(jobs)) done.get();
        } catch (ExecutionException failed) {
            throw failed.getCause() instanceof IOException broken ? broken : new IOException(failed.getCause());
        } catch (InterruptedException stopped) {
            throw new IOException(stopped);
        } finally {
            pool.shutdown();
        }
        jobs.clear();
    }

    /** Two archives can bring the same file. The first one stays unless the sizes differ. */
    static void unpack(Path archive, Path folder, int strip) throws IOException {
        Path root = folder.toAbsolutePath().normalize();
        try (ZipFile zip = new ZipFile(archive.toFile())) {
            for (Enumeration<? extends ZipEntry> all = zip.entries(); all.hasMoreElements();) {
                ZipEntry entry = all.nextElement();
                String name = entry.getName();
                for (int i = 0; i < strip; i++) name = name.substring(name.indexOf('/') + 1 > 0 ? name.indexOf('/') + 1 : name.length());
                if (entry.isDirectory() || name.isEmpty()) continue;
                Path target = root.resolve(name).normalize();
                if (!target.startsWith(root) || target.equals(root)) throw new IOException("A file name leaves its folder: " + name);
                if (Files.exists(target) && Files.size(target) == entry.getSize()) continue;
                Files.createDirectories(target.getParent());
                try (InputStream in = zip.getInputStream(entry)) {
                    Files.copy(in, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    /** The words of the page that name Lunar. The names in its code have no space behind them. */
    static String named(String script) {
        return script.replace("Lunar Client", "ATW Client").replace("LUNAR CLIENT", "ATW CLIENT").replace("\"Purchase Lunar+\"", "\"Not available\"");
    }

    static void page(Path file) throws IOException {
        String mark = "<script type=\"module\"", text = Files.readString(file).replace("\r\n", "\n").replace('\r', '\n');
        int at = text.indexOf(mark);
        if (at < 0 || text.indexOf(mark, at + 1) >= 0) throw new IOException("Lunar's menu page has changed, so ours cannot be linked into it");
        Files.writeString(file, text.substring(0, at) + "<script src=\"/atw.js\"></script>\n      " + text.substring(at));
        Path scripts = file.resolveSibling("static");
        if (!Files.isDirectory(scripts)) return;
        try (java.util.stream.Stream<Path> all = Files.list(scripts)) {
            for (Path each : (Iterable<Path>) all.sorted()::iterator) {
                String script = Files.readString(each), ours = named(script);
                if (!ours.equals(script)) Files.writeString(each, ours);
            }
        }
    }
}
