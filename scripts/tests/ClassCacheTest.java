package net.fabricmc.loader.atw;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;

/** The class cache's own decisions, without a game. Run by test_start_patch.py. */
public final class ClassCacheTest {
    /** A mod's plugin whose answer hangs on a setting. */
    public static final class Plugin implements IMixinConfigPlugin {
        static boolean fast = true;
        static int loaded;
        @Override public void onLoad(String mixinPackage) { loaded++; }
        @Override public String getRefMapperConfig() { return null; }
        @Override public boolean shouldApplyMixin(String target, String mixin) { return fast || !mixin.endsWith("Fast"); }
        @Override public List<String> getMixins() { return fast ? List.of("a.Extra") : null; }
    }

    private static void check(boolean right, String what) {
        if (!right) throw new AssertionError(what);
    }

    private static void jar(Path target, String text, long time) throws Exception {
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(target))) {
            ZipEntry entry = new ZipEntry("fabric.mod.json");
            entry.setTime(time);
            out.putNextEntry(entry);
            out.write(text.getBytes("UTF-8"));
        }
    }

    public static void main(String[] args) throws Exception {
        ClassLoader game = ClassCacheTest.class.getClassLoader();
        List<String> said = List.of("atw-class-cache-1", "load\t0\t" + Plugin.class.getName() + "\ta.mixin", "list\t0\t+a.Extra", "apply\t0\tnet.minecraft.A\ta.mixin.Fast\t1");
        check(ClassCache.replay(game, said) == null && Plugin.loaded == 1, "the same answers must do");
        Plugin.fast = false;
        check(ClassCache.replay(game, said) != null, "another answer went unnoticed");
        check(ClassCache.replay(game, List.of("atw-class-cache-0")) != null, "an old form went unnoticed");

        Path work = Path.of(args[0]), folder = Files.createDirectories(work.resolve("Häute 皮肤"));
        jar(work.resolve("one.jar"), "{}", 1_000_000_000_000L);
        jar(folder.resolve("one.jar"), "{}", 1_000_000_000_000L);
        jar(work.resolve("other.jar"), "{ }", 1_000_000_000_000L);
        check(ClassCache.contents(work.resolve("one.jar")).equals(ClassCache.contents(folder.resolve("one.jar"))), "the folder changed the key");
        check(!ClassCache.contents(work.resolve("one.jar")).equals(ClassCache.contents(work.resolve("other.jar"))), "another mod has the same key");

        Path caches = work.resolve("caches");
        for (int i = 0; i < 5; i++) {
            Path one = Files.createDirectories(caches.resolve("mods " + i));
            Files.writeString(one.resolve("bake.zip"), "x");
            Files.writeString(one.resolve("atw-plugins.txt"), "x");
            Files.setLastModifiedTime(one.resolve("atw-plugins.txt"), java.nio.file.attribute.FileTime.fromMillis(1_000_000L * (i + 1)));
        }
        Files.writeString(caches.resolve("mods 1").resolve("someone's.txt"), "x");
        Files.createDirectories(caches.resolve("Lunar's"));
        ClassCache.fewer(caches.resolve("mods 0"), 2);
        check(Files.exists(caches.resolve("mods 0/bake.zip")) && Files.exists(caches.resolve("mods 3/bake.zip")) && Files.exists(caches.resolve("mods 4/bake.zip")), "a cache in use is gone");
        check(!Files.exists(caches.resolve("mods 2")) && !Files.exists(caches.resolve("mods 1/bake.zip")), "old caches stay");
        check(Files.exists(caches.resolve("mods 1/someone's.txt")) && Files.exists(caches.resolve("Lunar's")), "something that is not ours is gone");
        System.out.println("cache ok");
    }
}
