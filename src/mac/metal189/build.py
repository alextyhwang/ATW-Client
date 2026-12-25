#!/usr/bin/env python3
"""Build the private macOS 26+, arm64 experiment from a reviewed checkout. Nothing is downloaded or installed."""
import argparse
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

HERE = Path(__file__).resolve().parent
REVISION = "d012bd06ea0965faeddf42e220e9a0a27b86a5a6"


def run(*command, cwd=None):
    subprocess.run(command, cwd=cwd, check=True)


def add_regions(source):
    # These two hooks stay local to the opt-in experiment. No changes to Apple's framework.
    base = source / "src/gl"
    with (base / "compat.mm").open("a", encoding="utf-8") as f:
        f.write('\n#include "region_state.inc"\n')
    shutil.copy(HERE / "region_state.inc", base)
    shader = (HERE / "regions.metal").read_text(encoding="utf-8")
    (base / "regions.inc").write_text('static const char* atwRegionShader = R"msl(' + shader + ')msl";\n'
                                      + (HERE / "regions.inc").read_text(encoding="utf-8") + "\n" + (HERE / "crowd.inc").read_text(encoding="utf-8"), encoding="utf-8")
    path = base / "draw.mm"
    code = path.read_text(encoding="utf-8")
    start = code.index("API void APIENTRY glMultiDrawArrays(")
    split = code.index("    if (drawcount > 1", start)
    code = (code[:start] + '#include "regions.inc"\n\n' + code[start:split] +
            '    if (mode == GL_QUADS && atwRegions(ctx, first, count, drawcount)) return;\n' + code[split:])
    path.write_text(code, encoding="utf-8")


def map_shader():
    shared = HERE.parents[2] / "weave-mods/optimal-zone/src/main/resources/atw-overlay/diorama.glsl"
    code = shared.read_text(encoding="utf-8").replace("vec", "float").replace("mod(", "fmod(")
    code = code.replace("greaterThan(abs(origin - ring.xy), float2(ring.z))", "abs(origin - ring.xy) > float2(ring.z)")
    return code.replace("float3 cutout) {", """float3 cutout, texture2d<float> terrain, texture2d<float> underside) {
    constexpr sampler lookup(coord::normalized,address::repeat,filter::nearest);
    #define columnAt(cell) terrain.sample(lookup, (cell + 0.5f) / 256.0f)
    #define spanAt(cell) underside.sample(lookup, (cell + float2(0.25f,0.5f)) / 256.0f)
    #define sideAt(cell) underside.sample(lookup, (cell + float2(0.75f,0.5f)) / 256.0f)""") + """
fragment float4 mapColor(Out o [[stage_in]], const device State* states [[buffer(1)]],
                         texture2d<float> terrain [[texture(0)]], texture2d<float> underside [[texture(1)]]) {
    const device State& s=states[o.state];
    return diorama(o.uv*256.0f,s.map[0].xy,s.map[1],s.map[2].xyz,s.map[3].xyz,terrain,underside);
}
"""


def build(checkout, out):
    if out.exists() and any(out.iterdir()):
        raise SystemExit("Use a new output directory outside the repository")
    if out.is_relative_to(HERE.parents[2]) or out.is_relative_to(checkout):
        raise SystemExit("Keep the results outside both repositories")
    rev = subprocess.check_output(["git", "-C", checkout, "rev-parse", "HEAD"], text=True).strip()
    if rev != REVISION:
        raise SystemExit("Review the driver sources and update the pin first")
    out.mkdir(parents=True, exist_ok=True)
    jdk = Path(os.environ.get("JAVA_HOME") or subprocess.check_output(["/usr/libexec/java_home"], text=True).strip())
    with tempfile.TemporaryDirectory(dir=out) as temp:
        root = Path(temp)
        source, obj, java = root / "driver", root / "build", root / "classes"
        # Use only committed files. The user's checkout and its build configuration stay untouched.
        run("git", "clone", "--local", "--no-hardlinks", "--no-checkout", checkout, source)
        run("git", "checkout", "--detach", REVISION, cwd=source)
        run("git", "apply", HERE / "compat.patch", cwd=source)
        add_regions(source)
        run("cmake", "-G", "Ninja", "-S", source, "-B", obj, "-DCMAKE_BUILD_TYPE=Release",
            "-DMGL_BUILD_TESTS=OFF", "-DCMAKE_OSX_DEPLOYMENT_TARGET=26.0", "-DCMAKE_OSX_ARCHITECTURES=arm64")
        run("cmake", "--build", obj, "-j", "4", "--target", "metalgldrv")
        driver = out / "libmetalgldrv.dylib"
        shutil.copy(obj / driver.name, driver)
        shutil.copy(source / "LICENCE", out / "LICENSE.metalgldrv")

        gen = obj / "gen"
        run(sys.executable, HERE / "generate.py", source / "registry/gl.xml", gen)
        flags = ["clang++", "-std=c++20", "-O2", "-I", gen, "-I", source / "include", "-lz"]
        recorder = out / "record.dylib"
        run(*flags, "-dynamiclib", "-I", jdk / "include", "-I", jdk / "include/darwin",
            HERE / "record.cpp", "-o", recorder)
        run(*flags, "-O3", "-fobjc-arc", "-framework", "Metal", "-framework", "Foundation",
            HERE / "replay.mm", HERE / "native.mm", HERE / "scene.mm", "-o", out / "replay")
        run(*flags[:3], "-O3", "-fobjc-arc", "-framework", "Metal", "-framework", "Foundation", HERE / "scenelab.mm", "-o", out / "scenelab")
        shutil.copy(HERE / "body.metal", out)
        (out / "scene.metal").write_text((HERE / "scene.metal").read_text(encoding="utf-8") + "\n" + map_shader(),
                                         encoding="utf-8")
        for lib in (recorder, driver):
            run("codesign", "--force", "--sign", "-", lib)
            run("codesign", "--verify", lib)
        java.mkdir()
        run(jdk / "bin/javac", "-source", "17", "-target", "17", "--add-exports",
            "java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED", "-d", java, HERE / "Bridge.java")
        manifest = root / "manifest"
        manifest.write_text("Premain-Class: com.atw.metal.Bridge\n")
        run(jdk / "bin/jar", "cfm", out / "bridge.jar", manifest, "-C", java, ".")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("checkout", type=Path)
    parser.add_argument("out", type=Path)
    args = parser.parse_args()
    build(args.checkout.resolve(), args.out.resolve())
