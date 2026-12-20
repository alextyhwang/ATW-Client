"""Build the independent ATW 1.8.9 Vulkan runtime from a private Windows seed."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
from tempfile import TemporaryDirectory
from zipfile import ZipFile, ZIP_DEFLATED

from dependencies import REV, dependencies, fetch
from verify import verify

ROOT = Path(__file__).resolve().parents[2]
LAB = ROOT / "build/vk-lab"
HERE = Path(__file__).resolve().parent
CACHE = LAB / "cache"
MC = "data/home/AppData/Roaming/.minecraft"
TOOLS = ("tiny-remapper-", "intermediary-", "yarn-", "kotlin-compiler-", "kotlin-script-",
         "kotlin-daemon-", "kotlin-reflect-", "trove4j-")


def patch(path, old, new):
    source = path.read_text(encoding="utf8")
    if source.count(old) != 1:
        raise ValueError(f"Unexpected upstream source in {path.name}: {old}")
    path.write_text(source.replace(old, new), encoding="utf8")


def prepare_sources(src):
    base = src / "src/main/java/net/vulkanmod"
    shutil.copytree(HERE / "java", base, dirs_exist_ok=True)
    mixins = src / "src/main/resources/vulkanmod.mixins.json"
    patch(mixins, '"feature.InGameHudMixin",', '"feature.InGameHudMixin",\n    "feature.SessionMixin",')
    display = src / "src/main/java/org/lwjgl/opengl/Display.kt"
    patch(display, "check(GLFW.glfwInit())", '''if (org.lwjgl.system.Platform.get() == org.lwjgl.system.Platform.MACOSX) {
            val loader = org.lwjgl.vulkan.VK.getFunctionProvider().getFunctionAddress("vkGetInstanceProcAddr")
            check(loader != 0L) { "MoltenVK loader unavailable" }
            org.lwjgl.glfw.GLFWVulkan.glfwInitVulkanLoader(loader)
        }
        check(GLFW.glfwInit())''')
    patch(mixins, '"perf.NoHitDelayMixin",', '"feature.MissDelayMixin",\n    "feature.EdgeMixin",')
    # Leave movement, AI and item simulation to vanilla, including the integrated server.
    for name in ("EntityTick", "MobAiThrottle", "CollisionOpt", "ItemEntityMerge"):
        patch(mixins, f'    "perf.{name}Mixin",\n', "")
    patch(base / "mixin/render/SettingsKeyMixin.java", "boolean down = Keyboard.",
          "net.vulkanmod.TerrainMap.tick(mc);\n        boolean down = Keyboard.")
    patch(base / "mixin/render/MinecraftClientMixin.java", "public class MinecraftClientMixin {", '''
public class MinecraftClientMixin {
    @Inject(method = "handleKeyInput", at = @At("HEAD"))
    private void atw$key(CallbackInfo ci) {
        net.vulkanmod.AtWControls.key(net.minecraft.client.MinecraftClient.getInstance());
    }''')
    patch(base / "vulkan/texture/GLTextureCache.java", "public class GLTextureCache {", '''
public class GLTextureCache {
    public static boolean hasImage(int id) { return cache.containsKey(id); }
    public static void updateRows(int id, int[] pixels, int first, int rows, int width) {
        VulkanImage image = cache.get(id);
        image.uploadSubTextureAsync(0, width, rows, 0, first, 4, 0, 0, width,
            convertPixels(pixels, width * rows));
    }''')
    patch(base / "mixin/feature/InGameHudMixin.java", "for (HudElement element :",
          "net.vulkanmod.TerrainMap.draw(mc, width, height, tickDelta);\n        for (HudElement element :")
    config = base / "config/VulkanModConfig.java"
    patch(config, 'FPS_DISPLAY, 0.0f, 0.0f', 'FPS_DISPLAY, 0.99f, 0.015f')
    patch(config, 'CLICK_COUNTER, 0.0f, 0.04f', 'CLICK_COUNTER, 0.5f, 0.015f')
    patch(config, 'Shows the current frame rate in the corner", false', 'Shows FPS and ping", true')
    patch(config, 'both mouse buttons", false', 'both mouse buttons", true')
    hud = base / "config/HudRenderer.java"
    patch(hud, 'MinecraftClient.getCurrentFps() + " FPS"', 'net.vulkanmod.AtWControls.stats(mc)')
    patch(hud, 'lines(mc, element);\n        int y = 0;', 'int y = 0;')
    patch(base / "mixin/render/AutoWorldMixin.java", "vulkanmod$posed++;",
          "vulkanmod$posed++;\n        net.vulkanmod.FrameSample.record();")
    # A mapped view is reused. The previous upload's limit can precede
    # the next aligned offset, e.g. 104 bytes followed by offset 128.
    patch(base / "vulkan/memory/UniformBuffers.java", "dst.position(offset);",
          "dst.clear().position(offset);")
    audio = src / "src/main/java/com/github/zarzelcow/legacylwjgl3/ALExtensions.java"
    patch(audio, "_devicePtr == -1L", "_devicePtr == 0L")
    patch(audio, "ALC10.alcMakeContextCurrent(_contextPtr);",
          'if (_contextPtr == 0L || !ALC10.alcMakeContextCurrent(_contextPtr)) '
          'throw new LWJGLException("Could not activate ALC context");')
    for pointer in ("_devicePtr", "_contextPtr"):
        patch(audio, pointer + " != -1L", pointer + " != 0L")
        patch(audio, pointer + " = -1L", pointer + " = 0L")
    # Loading screens can issue clears and display updates between game frames.
    # Vulkan command recording is illegal after the pass has already ended.
    patch(base / "vulkan/Drawer.java",
          "public static void clearAttachments(int v) {\n        if (skipRendering) return;",
          "public static void clearAttachments(int v) {\n        if (!getInstance().isRenderPassActive()) return;")
    # Acquiring an image again guarantees the previous present consumed its semaphore.
    drawer = base / "vulkan/Drawer.java"
    for operation in ("submitInfo.pSignalSemaphores", "presentInfo.pWaitSemaphores"):
        old = operation + "(stack.longs(renderFinishedSemaphores.get(currentFrame)))"
        patch(drawer, old, old.replace("currentFrame", "imageIndex"))
    vk = base / "vulkan/Vulkan.java"
    patch(vk, "stack.ints(frameQueueSize)", """stack.ints(Math.max(swapChainSupport.capabilities.minImageCount(),
                    Math.min(4, Math.max(2, Integer.getInteger("atw.vulkan.images", frameQueueSize)))))""")
    patch(vk, "if (hasMailbox) return", '''if (hasImmediate && "immediate".equals(System.getProperty("atw.vulkan.present")))
            return VK_PRESENT_MODE_IMMEDIATE_KHR;
        if (hasMailbox) return''')
    patch(vk, "createInfo.presentMode(presentMode);", '''createInfo.presentMode(presentMode);
            Initializer.LOGGER.info("[ATW] {}x{} present={} requestedImages={}", extent.width(), extent.height(),
                presentMode == VK_PRESENT_MODE_IMMEDIATE_KHR ? "immediate" :
                presentMode == VK_PRESENT_MODE_MAILBOX_KHR ? "mailbox" : "fifo", imageCount.get(0));''')
    patch(vk, "if(isDeviceSuitable(currentDevice)) {", """
                String requested = System.getProperty("atw.vulkan.device", "");
                if (!requested.isEmpty() && !deviceProperties.deviceNameString().equals(requested)) continue;
                if (isDeviceSuitable(currentDevice)) {""")
    patch(vk, "deviceInfo = new DeviceInfo(physicalDevice, deviceProperties);",
          'Initializer.LOGGER.info("[ATW] Vulkan GPU: " + deviceProperties.deviceNameString());\n'
          '            deviceInfo = new DeviceInfo(physicalDevice, deviceProperties);')
    patch(vk, "deviceFeatures.samplerAnisotropy(true);",
          "deviceFeatures.samplerAnisotropy(availableFeatures.samplerAnisotropy());")
    patch(vk, "createInfo.ppEnabledExtensionNames(getRequiredExtensions());", """
            PointerBuffer extensions = getRequiredExtensions();
            if (org.lwjgl.system.Platform.get() == org.lwjgl.system.Platform.MACOSX) {
                java.nio.IntBuffer n = stack.ints(0);
                vkEnumerateInstanceExtensionProperties((String)null, n, null);
                VkExtensionProperties.Buffer supported = VkExtensionProperties.calloc(n.get(0), stack);
                vkEnumerateInstanceExtensionProperties((String)null, n, supported);
                String portability = "VK_KHR_portability_enumeration";
                if (supported.stream().anyMatch(e -> portability.equals(e.extensionNameString()))) {
                    PointerBuffer merged = stack.mallocPointer(extensions.remaining() + 1);
                    merged.put(extensions).put(stack.UTF8(portability)).flip();
                    extensions = merged;
                    createInfo.flags(1); // VK_INSTANCE_CREATE_ENUMERATE_PORTABILITY_BIT_KHR
                }
            }
            createInfo.ppEnabledExtensionNames(extensions);""")
    patch(vk, "createInfo.ppEnabledExtensionNames(asPointerBuffer(DEVICE_EXTENSIONS));", """
            Set<String> required = new java.util.HashSet<>(DEVICE_EXTENSIONS);
            java.nio.IntBuffer n = stack.ints(0);
            vkEnumerateDeviceExtensionProperties(physicalDevice, (String)null, n, null);
            VkExtensionProperties.Buffer supported = VkExtensionProperties.calloc(n.get(0), stack);
            vkEnumerateDeviceExtensionProperties(physicalDevice, (String)null, n, supported);
            String subset = "VK_KHR_portability_subset";
            if (supported.stream().anyMatch(e -> subset.equals(e.extensionNameString()))) required.add(subset);
            createInfo.ppEnabledExtensionNames(asPointerBuffer(required));""")
    hook = base / "mixin/render/MinecraftClientMixin.java"
    patch(hook, "drawer.endRenderPass();",
          "if (!drawer.isRenderPassActive()) return;\n        drawer.endRenderPass();")
    patch(hook, "Initializer.initVulkanRenderer(windowHandle);",
          'Initializer.initVulkanRenderer(windowHandle);\n'
          '        if (!Initializer.vulkanReady) throw new IllegalStateException("ATW Vulkan startup failed");')


def run(java, *args, cwd):
    result = subprocess.run([str(java), *map(str, args)], cwd=cwd)
    if result.returncode:
        raise RuntimeError(f"{java.name} failed in {cwd.name} ({result.returncode})")


def compile_game(java, work, mc, game):
    original = mc / "versions/1.8.9/1.8.9.jar"
    if hashlib.sha1(original.read_bytes()).hexdigest() != "3870888a6c3d349d3771a3e9d16c9bf5e076b908":
        raise ValueError("Expected a vanilla 1.8.9 client")
    for mapping, before, after in [("intermediary-1.8.9-v2", "official", "intermediary"),
                                    ("yarn-1.8.9+build.388-v2", "intermediary", "named")]:
        output = work / "intermediary.jar" if after == "intermediary" else game
        with ZipFile(CACHE / (mapping + ".jar")) as z:
            (work / "map.tiny").write_bytes(z.read("mappings/mappings.tiny"))
        run(java, "-jar", CACHE / "tiny-remapper-0.10.4-fat.jar", original, output,
            "map.tiny", before, after, "--fixpackageaccess", cwd=work)
        original = output


def compile_mod(jdk, work, game, libs, jar):
    with ZipFile(CACHE / "source.zip") as z:
        z.extractall(work)
    src = work / ("VulkanMod-LWJGL3-1.8.9-" + REV)
    prepare_sources(src)
    classes = work / "classes"
    shutil.copytree(src / "src/main/resources", classes)
    patch(classes / "fabric.mod.json", "${version}", "1.0.0-atw")
    shutil.copyfile(src / "LICENSE", classes / "LICENSE-HOP")
    shutil.copyfile(src / "LICENSE", jar.parents[1] / "LICENSE-HOP.txt")
    sources = src / "src/main/java"
    cp = os.pathsep.join(map(str, (game, *libs, classes)))
    run(jdk / "java", "-cp", str(CACHE / "*"), "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler",
        "-no-stdlib", "-no-reflect", "-jvm-target", "17", "-cp", cp, "-d", classes,
        sources, *sources.rglob("*.kt"), cwd=work)
    paths = [f'"{p.as_posix()}"' for p in sources.rglob("*.java")]
    (work / "java.txt").write_text("\n".join(paths), encoding="utf8")
    run(jdk / "javac", "-proc:none", "-encoding", "UTF-8", "--release", "17", "-cp", cp,
        "-d", classes, "@java.txt", cwd=work)
    with ZipFile(jar, "w", ZIP_DEFLATED) as z:
        for file in sorted(classes.rglob("*")):
            if file.is_file():
                z.write(file, file.relative_to(classes).as_posix())


def add_launcher(package, seed, target):
    windows = target == "windows"
    args = [
        "-Dorg.lwjgl.system.stackSize=1024", "-Xms512M", "-Xmx3072M", "-Dfabric.development=true",
        "--add-opens=java.base/java.lang=ALL-UNNAMED", "--add-opens=java.base/java.nio=ALL-UNNAMED",
    ]
    if windows:
        args.append('"-Datw.vulkan.device=NVIDIA GeForce RTX 4070"')
        shutil.copyfile(ROOT / "cmake-build-weave141/atw-launch.exe", package / "atw-launch.exe")
        for dll in ("Qt6Core", "Qt6Gui", "Qt6Network", "Qt6Svg", "Qt6Widgets",
                    "libgcc_s_seh-1", "libstdc++-6", "libwinpthread-1"):
            shutil.copy(seed / (dll + ".dll"), package)
        for folder in ("platforms", "tls", "imageformats", "iconengines", "styles", "runtime/java"):
            shutil.copytree(seed / folder, package / folder)
        cmd = "Start ATW Vulkan.cmd"
        (package / cmd).write_text((HERE / cmd).read_text(encoding="ascii"), encoding="ascii", newline="\r\n")
    else:
        args.append("-XstartOnFirstThread")
        script = "Start ATW Vulkan.command"
        (package / script).write_text((HERE / script).read_text(encoding="ascii"), encoding="ascii", newline="\n")
        (package / script).chmod(0o755)
    sep = ";" if windows else ":"
    args.extend(["-cp", f"minecraft-1.8.9.jar{sep}lib/*", "net.fabricmc.loader.impl.launch.knot.KnotClient",
                 "--accessToken", "0", "--version", "1.8.9", "--gameDir", ".", "--assetsDir", "assets",
                 "--assetIndex", "1.8", "--userProperties", "{}", "--width", "1600", "--height", "900"])
    (package / "vulkan/launch.args").write_text("\n".join(args) + "\n", encoding="ascii")
    shutil.copy(HERE / "NOTICE.txt", package)


def build(seed, java_home, dest, target):
    if dest.exists():
        raise ValueError("Select a new private output folder")
    fetch(CACHE)
    jdk = java_home / "bin"
    mc = seed / MC
    # Keep build tools, launcher accounts and all existing profiles outside this copy.
    with TemporaryDirectory(dir=LAB) as temp:
        work = Path(temp)
        package = work / "stage"
        stage = package / "vulkan"
        lib = stage / "lib"
        lib.mkdir(parents=True)
        (stage / "mods").mkdir()
        for name in dependencies():
            if name.endswith(".jar") and not name.startswith(TOOLS):
                if "-natives-" in name and not name.endswith("-natives-" + target + ".jar"):
                    continue
                shutil.copyfile(CACHE / name, lib / name)
        info = json.loads((mc / "versions/1.8.9/1.8.9.json").read_text(encoding="utf8"))
        for dep in info["libraries"]:
            artifact = dep["downloads"].get("artifact")
            if not artifact or dep["name"].startswith(("org.apache.logging.log4j:", "org.lwjgl.lwjgl:")):
                continue
            path = mc / "libraries" / artifact["path"]
            if hashlib.sha1(path.read_bytes()).hexdigest() != artifact["sha1"]:
                raise ValueError(f"Library verification failed: {path.name}")
            shutil.copyfile(path, lib / path.name)
        glu = "lwjgl_util/2.9.4-nightly-20150209/lwjgl_util-2.9.4-nightly-20150209.jar"
        shutil.copy(mc / "libraries/org/lwjgl/lwjgl" / glu, lib)
        game = stage / "minecraft-1.8.9.jar"
        compile_game(jdk / "java", work, mc, game)
        compile_mod(jdk, work, game, sorted(lib.glob("*.jar")), stage / "mods/atw-vulkan.jar")
        source = mc / "lunarclient"
        pack, = (source / "resourcepacks").glob("*ATW's Pack*.zip")
        (stage / "resourcepacks").mkdir()
        shutil.copyfile(pack, stage / "resourcepacks/ATW.zip")
        shutil.copytree(source / "assets", stage / "assets")
        (stage / "options.txt").write_text('resourcePacks:["ATW.zip"]\nenableVsync:false\nmaxFps:260\nrenderDistance:8\nmusic:0.0\nshowInventoryAchievementHint:false\n', encoding="ascii")
        (stage / "target").write_text(target, encoding="ascii")
        add_launcher(package, seed, target)
        verify(package)
        package.rename(dest)


def archive(package):
    # Archive only the clean staging folder, immediately after verification.
    output = package.with_name(package.name + ".zip")
    if output.exists():
        raise FileExistsError(output)
    with TemporaryDirectory(dir=package.parent) as temp:
        staged = Path(temp) / output.name
        write_archive(package, staged)
        staged.rename(output)
    print(f"Verified {output.name}: {output.stat().st_size:,} bytes")


def write_archive(package, output):
    # Windows seed assets may have a 1601 file time. Clamp to the ZIP epoch.
    with ZipFile(output, "x", ZIP_DEFLATED, compresslevel=6, strict_timestamps=False) as z:
        for path in sorted(package.rglob("*")):
            if path.is_file():
                z.write(path, path.relative_to(package.parent).as_posix())
                if path.suffix == ".command":
                    entry = z.filelist[-1]
                    entry.create_system = 3
                    entry.external_attr = 0o100755 << 16
    with ZipFile(output) as z:
        if z.testzip() is not None:
            raise ValueError("Archive failed CRC check")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--seed", type=Path, required=True)
    parser.add_argument("--jdk", type=Path, default=ROOT / "runtime/java")
    parser.add_argument("--target", choices=["windows", "macos-arm64"], required=True)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--zip", action="store_true", help="Also create a private archive next to the build")
    args = parser.parse_args()
    build(args.seed.resolve(), args.jdk.resolve(), args.out.resolve(), args.target)
    if args.zip:
        archive(args.out.resolve())
