import io.github.imcinq.puremetal.iris.MetalIrisShaderTranslator;
import java.nio.ByteBuffer; import java.nio.file.*; import java.util.*; import java.util.concurrent.*; import java.util.regex.*;
import net.irisshaders.iris.pipeline.transform.*; import net.irisshaders.iris.samplers.*;
import org.lwjgl.util.shaderc.Shaderc;
/**
 * Shaders Iris finished for Vulkan (enableDebugOptions=true in iris.properties writes them to patched_shaders) to Metal text, with the
 * translator of macos-metal-shaders (Apache-2.0; its MetalIrisShaderTranslator.java has to be beside this) and the compile options of Iris 1.12.
 * On the class path: Iris, Minecraft and its libraries, LWJGL with shaderc and spvc. Start with -Dorg.lwjgl.system.stackSize=8192.
 * Translate IN OUT; then msl_check OUT on a Mac. docs/research/shaders-everywhere.md
 */
public class Translate {
    static final Pattern BLOCK = Pattern.compile("layout\\s*\\(([^)]*)\\)\\s*(?:readonly |writeonly |coherent |restrict )*(uniform|buffer)\\s+(\\w+)\\s*(\\w*)\\s*(?:\\[(\\d+)\\])?");
    static ByteBuffer spirv(String text, boolean vertex, String name) {
        long c = Shaderc.shaderc_compiler_initialize(), o = Shaderc.shaderc_compile_options_initialize();
        Shaderc.shaderc_compile_options_set_target_env(o, 0, 4202496); Shaderc.shaderc_compile_options_set_target_spirv(o, 66816); Shaderc.shaderc_compile_options_set_optimization_level(o, 2);
        long r = Shaderc.shaderc_compile_into_spv(c, text, vertex ? 0 : 1, name, "main", o);
        if (Shaderc.shaderc_result_get_compilation_status(r) != 0) throw new IllegalStateException("GLSL: " + Shaderc.shaderc_result_get_error_message(r).lines().findFirst().orElse(""));
        return Shaderc.shaderc_result_get_bytes(r);
    }
    static void draws(String text, PatchShaderType stage, Map<Integer, ShaderResourceLayout.Descriptor> into) {
        Matcher m = BLOCK.matcher(text);
        while (m.find()) {
            String q = m.group(1).replace(" ", ""); if (!q.contains("set=1")) continue;
            Matcher b = Pattern.compile("binding=(\\d+)").matcher(q); if (!b.find()) continue;
            int at = Integer.parseInt(b.group(1)), n = m.group(5) == null ? 1 : Integer.parseInt(m.group(5)); String type = m.group(3);
            boolean sampler = type.matches("[iu]?sampler\\w+");
            var kind = sampler ? ShaderResourceLayout.Kind.SAMPLER : type.matches("[iu]?image\\w+") ? ShaderResourceLayout.Kind.IMAGE : m.group(2).equals("buffer") ? ShaderResourceLayout.Kind.STORAGE_BUFFER : ShaderResourceLayout.Kind.UNIFORM_BUFFER;
            into.putIfAbsent(at, new ShaderResourceLayout.Descriptor(sampler ? m.group(4) : type, kind, sampler ? type.toUpperCase(Locale.ROOT) : type, n, 1, at, null, Set.of(stage)));
        }
    }
    public static void main(String[] a) throws Exception {
        var pool = Executors.newFixedThreadPool(4); var why = new ConcurrentSkipListMap<String, Integer>(); var counts = new ConcurrentSkipListMap<String, Integer>(); var jobs = new ArrayList<Future<?>>();
        Path out = Path.of(a[1]); Files.createDirectories(out);
        for (Path v : Files.list(Path.of(a[0])).filter(p -> p.toString().endsWith(".vsh")).sorted().toList()) jobs.add(pool.submit(() -> {
            String base = v.getFileName().toString().replace(".vsh", ""); Path f = v.resolveSibling(base + ".fsh");
            try {
                String vt = Files.readString(v), ft = Files.readString(f); var all = new TreeMap<Integer, ShaderResourceLayout.Descriptor>();
                draws(vt, PatchShaderType.VERTEX, all); draws(ft, PatchShaderType.FRAGMENT, all);
                var map = MetalIrisShaderTranslator.DrawBindingMap.fromDescriptors(List.copyOf(all.values())); var heap = new VulkanHeapLayout(128, 2048, 256, 128);
                Files.writeString(out.resolve(base + ".v.metal"), MetalIrisShaderTranslator.translate(spirv(vt, true, base), PatchShaderType.VERTEX, heap, map, false).source());
                Files.writeString(out.resolve(base + ".f.metal"), MetalIrisShaderTranslator.translate(spirv(ft, false, base), PatchShaderType.FRAGMENT, heap, map, false).source());
                counts.merge("pairs translated", 1, Integer::sum);
            } catch (Throwable e) { counts.merge("pairs refused", 1, Integer::sum); why.merge(String.valueOf(e).substring(0, Math.min(230, String.valueOf(e).length())), 1, Integer::sum); }
        }));
        for (var j : jobs) j.get(); pool.shutdown(); System.out.println(Path.of(a[0]).getFileName() + " " + counts); why.forEach((w, n) -> System.out.println("   " + n + " x " + w));
    }
}
