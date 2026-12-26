"""Build the ATW mod for modern Minecraft.

build.py --cache DIR --out DIR --java JAVA.EXE [--test] VERSION...

One set of sources serves every version. Lines between //#if MC >= 12100 ... //#endif are kept or
dropped per version (1.21 is 12100, 26.4.1 is 260401). Tools and game files come from
tools/setup.py and tools/names.py. --java is any Java 21 or newer; it only runs the tools.
"""
import argparse, concurrent.futures as cf, json, os, re, shutil, subprocess, sys, tempfile, zipfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
MODS = HERE.parent / "weave-mods"
LEVELHEAD = MODS / "atw-levelhead/src/main/java"
REBRAND = MODS / "atw-rebrand/src/main/java/com/atw/rebrand"
OVERLAY = MODS / "optimal-zone/src/main"
# Files of the 1.8.9 mods compiled as they are, apart from the names they import. The menu pages keep
# their package; modern/src has the layer under them (Paint, Backdrop, ...) in the same one.
SHARED = [LEVELHEAD / "com/atw/levelhead" / n for n in (
    "config/LevelHeadConfig.java", "data/LevelheadProvider.java", "data/LevelTag.java", "data/HttpJsonClient.java", "data/BedwarsPlayerStats.java",
    "data/BedwarsFetchResult.java", "data/BedwarsStatFormatter.java", "data/HypixelBedwarsProvider.java")] + [REBRAND / n for n in (
    "connect/Attempt.java", "connect/Pulse.java",
    "hook/LunarNames.java", "look/Account.java", "look/Body.java", "look/Certificate.java", "look/Look.java", "look/LookException.java", "look/Problem.java", "look/Profile.java", "look/ProfileApi.java",
    "look/IncludedSkins.java", "look/RecentSkins.java", "look/SkinImage.java", "look/SkinList.java", "marks/Answers.java", "marks/AtwService.java", "marks/DawnPresence.java", "marks/Mark.java", "marks/Marks.java", "skin/MarkRow.java", "skin/Columns.java", "skin/HudMenu.java", "skin/Icon.java", "skin/LauncherLink.java", "skin/LookPage.java", "skin/ModAbout.java", "skin/ModCard.java", "skin/Crown.java", "skin/AskBox.java", "skin/Question.java", "skin/QuitBox.java", "skin/ProfileKeys.java", "skin/ModSections.java", "skin/ModSide.java", "skin/PackLink.java", "skin/PackLooks.java", "skin/PackSide.java", "skin/PacksPage.java", "skin/Page.java", "skin/Pictures.java", "skin/Reveal.java",
    "skin/GuiScale.java", "skin/Living.java", "skin/Numbers.java", "skin/NumberBox.java", "skin/Air.java", "skin/MovingPicture.java", "skin/Scroll.java", "skin/Search.java", "skin/FoundMods.java", "skin/Offered.java", "skin/Room.java", "skin/ShaderEngine.java", "skin/ShaderLink.java", "skin/ShaderPictures.java", "skin/ShaderPreview.java",
    "skin/Shaders.java", "skin/Skeleton.java", "skin/ShadersPage.java", "skin/ShaderTry.java", "skin/SettingsSide.java", "skin/Surface.java", "skin/TextBox.java", "skin/TextLine.java", "skin/Theme.java", "skin/Type.java", "skin/Version.java", "skin/Wheel.java", "skin/Wordmark.java")] + sorted((OVERLAY / "java/com/atw/optimalzone/map").glob("*.java"))
# Needed to compile our copy of Mod Menu's API, but only Mod Menu itself brings it to the game.
ABSENT = {"UpdateChecker.class"}
OLD = "com.atw.modern.old."
RENAMES = {
    "net.minecraft.util.EnumChatFormatting": "com.atw.modern.game.EnumChatFormatting",
    **{name: OLD + name.rsplit(".", 1)[1] for name in (
        "net.minecraft.client.renderer.texture.DynamicTexture", "net.minecraft.client.renderer.GlStateManager", "net.minecraft.client.resources.DefaultPlayerSkin",
        "net.minecraft.client.resources.ResourcePackRepository", "net.minecraft.client.settings.GameSettings", "net.minecraft.client.gui.GuiScreenResourcePacks",
        "net.minecraft.client.gui.GuiButton", "net.minecraft.util.ResourceLocation", "net.minecraft.util.Session", "net.minecraft.client.Minecraft",
        "org.lwjgl.input.Mouse", "org.lwjgl.input.Keyboard", "org.lwjgl.opengl.Display")},
    'order("open");\n': 'order("open");\n        order.addProperty("version", MainMenu.version());\n',
}

# Classes of the game that only moved: since when, where they are now, where they were before. Sources name the newest place, in imports and in the targets of mixins.
MOVED = [
    (260400, "com.mojang.blaze3d.pipeline.RenderPipeline", "com.mojang.renderpearl.api.pipeline.RenderPipeline"),
    (260400, "com.mojang.blaze3d.vertex.VertexFormat", "com.mojang.renderpearl.api.vertex.VertexFormat"),
    (260300, "com.mojang.renderpearl.api.pipeline.RenderPipeline", "com.mojang.blaze3d.pipeline.RenderPipeline"),
    (260300, "com.mojang.renderpearl.api.vertex.VertexFormat", "com.mojang.blaze3d.vertex.VertexFormat"),
    (260300, "com.mojang.renderpearl.api.GpuFormat", "com.mojang.blaze3d.GpuFormat"),
    (260300, "com.mojang.renderpearl.api.buffers.GpuBuffer", "com.mojang.blaze3d.buffers.GpuBuffer"),
    (260300, "com.mojang.renderpearl.api.commands.RenderPass", "com.mojang.blaze3d.systems.RenderPass"),
    (260300, "com.mojang.renderpearl.api.device.GpuSurface", "com.mojang.blaze3d.systems.GpuSurface"),
    (260300, "com.mojang.renderpearl.api.pipeline.BindGroupLayout", "com.mojang.blaze3d.pipeline.BindGroupLayout"),
    (260300, "com.mojang.renderpearl.api.pipeline.ColorTargetState", "com.mojang.blaze3d.pipeline.ColorTargetState"),
    (260300, "com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline", "com.mojang.blaze3d.pipeline.CompiledRenderPipeline"),
    (260300, "com.mojang.renderpearl.api.pipeline.PrimitiveTopology", "com.mojang.blaze3d.PrimitiveTopology"),
    (260300, "com.mojang.renderpearl.api.pipeline.ShaderType", "com.mojang.blaze3d.shaders.ShaderType"),
    (260300, "com.mojang.renderpearl.api.pipeline.UniformType", "com.mojang.blaze3d.shaders.UniformType"),
]


def moved(text, mc):
    """The names as this version has them. Newest first, so a class that moved twice goes back both steps."""
    for since, now, before in MOVED:
        if mc < since:
            for old, new in ((now, before), (now.replace(".", "/"), before.replace(".", "/"))):
                text = re.sub(re.escape(old) + r"\b", new, text)
    return text


def number(version):
    parts = [int(p) for p in version.split(".")] + [0]
    return parts[0] * 10000 + parts[1] * 100 + parts[2]


def preprocess(text, mc, name):
    out, stack = [], []
    for line in text.splitlines():
        command = re.match(r"\s*//#(if|elif|else|endif)\b(.*)", line)
        if not command:
            out.append(line if all(s[0] for s in stack) else "")
            continue
        kind, rule = command[1], command[2].strip()
        true = bool(rule) and bool(eval(rule.replace("&&", " and ").replace("||", " or "), {"__builtins__": {}}, {"MC": mc}))
        if kind == "if":
            stack.append([true, true])
        elif kind == "elif":
            stack[-1][0] = true and not stack[-1][1]
            stack[-1][1] |= true
        elif kind == "else":
            stack[-1][0] = not stack[-1][1]
        else:
            stack.pop()
        out.append("")
    if stack:
        raise SystemExit("Unclosed //#if in " + name)
    return "\n".join(out) + "\n"


def wanted(text, mc):
    """A file whose first line is //#only RULE exists on those versions alone."""
    first = text.split("\n", 1)[0]
    if not first.startswith("//#only "):
        return True
    return bool(eval(first[8:].replace("&&", " and ").replace("||", " or "), {"__builtins__": {}}, {"MC": mc}))


def map_shader(mc):
    """The angled map: the text 1.8.9 uses, with the lines around it that this version's pipeline wants. Name in the jar, text."""
    shared = (OVERLAY / "resources/atw-overlay/diorama.glsl").read_text("utf-8")
    if mc < 11700:
        return "atw-overlay/diorama.glsl", shared
    text = preprocess((HERE / "shaders/diorama.fsh").read_text("utf-8"), mc, "diorama.fsh")
    if "//#shared" not in text:
        raise SystemExit("No place for the shared text in diorama.fsh")
    return "assets/atw/shaders/core/diorama.fsh", text.replace("//#shared", shared).lstrip()


def look(out):
    """Pictures, letters, icons and sounds of the menus: one small mod for all versions."""
    res = HERE.parent / "res"
    with zipfile.ZipFile(out / "ATW-look.jar", "w", zipfile.ZIP_DEFLATED) as jar:
        jar.writestr("fabric.mod.json", json.dumps({"schemaVersion": 1, "id": "atw-look", "version": "0.1.0", "name": "ATW Client look", "environment": "client"}, indent=1))
        jar.write(res / "fonts/ATW-Pixel.ttf", "atw-rebrand/ATW-Pixel.ttf")
        for name in ("mod-texts.json", "mod-tabs.json", "search-words.json", "settings-shown.json"):
            jar.write(res / name, "atw-rebrand/" + name)
        for path in sorted((res / "menu").glob("*.jpg")):
            jar.write(path, "atw-rebrand/menu/" + path.name)
        for path in sorted((res / "mod-icons").glob("*.png")):
            if path.name != "sheet.png":
                jar.write(path, "atw-rebrand/icons/" + path.name)
        # The marks beside players' names, as letters of a font (marks/Mark.java).
        jar.write(res / "marks/row.png", "assets/atw/textures/font/marks.png")
        jar.writestr("assets/atw/font/marks.json", json.dumps({"providers": [{"type": "bitmap", "file": "atw:font/marks.png", "height": 8, "ascent": 7, "chars": ["\uf5a0\uf5a2\uf5a4"]}]}))
        sounds = ("techno", "ready")
        jar.writestr("assets/atw/sounds.json", json.dumps({name: {"sounds": ["atw:" + name]} for name in sounds}, indent=1))
        for name in sounds:
            jar.write(res / "sounds" / (name + ".ogg"), f"assets/atw/sounds/{name}.ogg")


# The sizes of the logo pictures in Lunar's jars, and of the seasonal ones, which stay empty. The packager stops at a new one.
LOGOS = [(16, 16), (22, 22), (24, 24), (32, 32), (63, 40), (64, 59), (64, 64), (100, 100), (128, 117), (215, 33), (216, 33), (256, 256), (300, 60), (360, 60), (390, 60), (430, 66), (440, 88), (1280, 360)]
HATS = [(60, 82), (64, 59), (128, 117), (256, 234)]


def brand():
    """The pictures for ATW's name in Lunar's menus (modern/start, Brand), drawn as for 1.8.9."""
    from PIL import Image
    sys.path.insert(0, str(HERE.parent / "scripts"))
    from patch_lunar_branding import logo_png
    res = HERE.parent / "res"
    icon = Image.open(res / "branding/lettermark.png").convert("RGBA")
    yield "logo/atw.svg", (res / "branding/atw.svg").read_bytes()
    for folder, sizes in (("logo", LOGOS), ("hat", HATS)):
        for size in sizes:
            yield f"{folder}/{size[0]}x{size[1]}.png", logo_png(icon, size, folder == "hat")
    for path in sorted((res / "lunar-overrides").rglob("*")):
        if path.is_file():
            yield "overrides/" + path.relative_to(res / "lunar-overrides").as_posix(), path.read_bytes()


def start(options):
    """ATW-start.jar: what goes into Lunar's own files, and the program that puts it there after a download (Setup)."""
    work = Path(tempfile.mkdtemp(prefix="atw-start-"))
    try:
        tools = options.cache / "tools"
        compiled = subprocess.run([str(options.java), "-jar", str(next(tools.glob("ecj-*.jar"))), "-17", "-proc:none", "-nowarn", "-g", "-encoding", "UTF-8", "-d", str(work),
                                   "-cp", os.pathsep.join(map(str, tools.glob("asm-*.jar"))), str(HERE / "start")], capture_output=True, text=True)
        if compiled.returncode:
            raise SystemExit(compiled.stderr)
        with zipfile.ZipFile(options.out / "ATW-start.jar", "w", zipfile.ZIP_DEFLATED) as jar:
            for path in sorted(work.rglob("*.class")):
                # Always the same bytes for the same source: the class cache depends on them.
                jar.writestr(zipfile.ZipInfo(path.relative_to(work).as_posix()), path.read_bytes(), zipfile.ZIP_DEFLATED)
            for name, data in brand():
                jar.writestr(zipfile.ZipInfo("brand/" + name), data, zipfile.ZIP_DEFLATED)
            # The program also runs on the player's computer, where nothing but Java is sure to be there.
            for name in ("asm", "asm-tree"):
                with zipfile.ZipFile(next(p for p in tools.glob(name + "-*.jar") if p.name[len(name) + 1].isdigit())) as library:
                    for entry in sorted(library.namelist()):
                        if entry.startswith("org/objectweb/") and entry.endswith(".class"):
                            jar.writestr(zipfile.ZipInfo(entry), library.read(entry), zipfile.ZIP_DEFLATED)
    finally:
        shutil.rmtree(work, ignore_errors=True)


def asm(cache): return [str(p) for p in (cache / "tools").glob("asm-*.jar")]


def checks(options):
    """tools/Hooks.java, once for all versions. The Java that runs the tools may have no compiler."""
    subprocess.run([str(options.java), "-jar", str(next((options.cache / "tools").glob("ecj-*.jar"))), "-17", "-proc:none", "-nowarn", "-encoding", "UTF-8", "-d", str(options.checks),
                    "-cp", os.pathsep.join(asm(options.cache)), str(HERE / "tools/Hooks.java")], check=True)


def build(version, options):
    cache, mc, java = options.cache, number(version), str(options.java)
    root, plain = cache / version, number(version) >= 260100
    tools = {p.name.rsplit("-", 1)[0]: p for p in (cache / "tools").glob("*.jar") if not p.name.startswith(("intermediary", "ecj"))}
    libraries = [p for p in (root / "libraries.txt").read_text().splitlines()]
    game = root / ("client.jar" if plain else "named.jar")
    api = [str(p) for p in (cache / "tools").glob("*.jar") if p.name.startswith(("sponge-mixin", "fabric-loader"))]
    api += [str(p) for p in (root / "beside").glob("*.jar")]
    work = Path(tempfile.mkdtemp(prefix="atw-" + version + "-"))
    try:
        sources = [(p, p.relative_to(HERE / "src/main/java")) for p in (HERE / "src/main/java").rglob("*.java")]
        fast = HERE.parent / "fast/src/main/java"
        sources.extend((p, p.relative_to(fast)) for p in fast.rglob("*.java"))
        if options.test:
            sources += [(p, p.relative_to(HERE / "src/test/java")) for p in (HERE / "src/test/java").rglob("*.java")]
            sources.append((MODS / "atw-rebrand/src/test/java/com/atw/rebrand/skin/RowCheck.java", Path("com/atw/rebrand/skin/RowCheck.java")))
        for path, relative in sources + [(p, Path("shared") / p.name) for p in SHARED]:
            text = path.read_text("utf-8")
            if path in SHARED:
                for old, new in RENAMES.items():
                    text = text.replace(old, new)
            if not wanted(text, mc) or path.name == "DioramaShader.java" and mc >= 11700:
                continue
            target = work / "src" / relative
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(moved(preprocess(text, mc, path.name), mc), "utf-8")
        compiled = subprocess.run([java, "-jar", str(next((cache / "tools").glob("ecj-*.jar"))), "-17", "-proc:none", "-nowarn", "-g", "-encoding", "UTF-8", "-d", str(work / "classes"),
                                   "-cp", os.pathsep.join([str(game), *api, *libraries]), str(work / "src")], capture_output=True, text=True)
        if compiled.returncode:
            return version, False, compiled.stderr.replace(str(work), "")
        mixins = sorted(p.stem for p in (work / "src/com/atw/modern/mixin").glob("*.java"))
        named = work / "named.jar"
        with zipfile.ZipFile(named, "w", zipfile.ZIP_DEFLATED) as jar:
            for path in sorted((work / "classes").rglob("*.class")):
                if path.name not in ABSENT:
                    jar.write(path, path.relative_to(work / "classes").as_posix())
            jar.writestr(*map_shader(mc))
            if mc in (12111, 260401):
                text = preprocess((HERE / "shaders/words_depth.fsh").read_text("utf-8"), mc, "words_depth.fsh")
                jar.writestr("assets/atw/shaders/core/words_depth.fsh", "\n".join(line for line in text.splitlines() if line.strip()) + "\n")
            jar.writestr("fabric.mod.json", json.dumps({
                "schemaVersion": 1, "id": "atw", "version": "0.1.0", "name": "ATW Client", "environment": "client",
                "mixins": ["atw.mixins.json"], "depends": {"minecraft": version, "atw-look": "*"}}, indent=1))
            jar.writestr("atw.mixins.json", json.dumps({
                "required": True, "package": "com.atw.modern.mixin", "compatibilityLevel": "JAVA_17", "client": mixins, "injectors": {"defaultRequire": 1}}, indent=1))
        # Before names are changed: whether everything our mixins reach for is there in this version.
        hooks = subprocess.run([java, "-cp", os.pathsep.join([str(options.checks), *asm(cache)]), "Hooks", str(named), str(game), *api, *libraries], capture_output=True, text=True)
        if hooks.returncode:
            return version, False, f"looking for the hooks ended with {hooks.returncode}\n" + hooks.stderr[-3000:] + hooks.stdout
        out = options.out / f"ATW-{version}.jar"
        if plain:
            shutil.copyfile(named, out)
        else:
            run = subprocess.run([java, "-cp", os.pathsep.join([str(cache / "classes"), *map(str, tools.values())]), "Remap", "mod", str(named), str(out), str(root), *libraries, *api],
                                 capture_output=True, text=True)
            if run.returncode:
                return version, False, f"changing the names ended with {run.returncode}\n" + run.stderr[-3000:] + run.stdout[-1000:]
        return version, True, f"{out.stat().st_size >> 10} KB"
    finally:
        shutil.rmtree(work, ignore_errors=True)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--cache", type=Path, required=True)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--java", type=Path, required=True)
    parser.add_argument("--test", action="store_true")
    parser.add_argument("versions", nargs="+")
    options = parser.parse_args()
    options.out.mkdir(parents=True, exist_ok=True)
    look(options.out)
    start(options)
    options.checks = Path(tempfile.mkdtemp(prefix="atw-checks-"))
    checks(options)
    bad = 0
    with cf.ThreadPoolExecutor(5) as pool:
        for version, good, words in pool.map(lambda v: build(v, options), options.versions):
            print(("built " if good else "FAILED ") + version, words if good else "\n" + words[:6000], flush=True)
            bad += not good
    shutil.rmtree(options.checks, ignore_errors=True)
    sys.exit(bool(bad))


if __name__ == "__main__":
    main()
