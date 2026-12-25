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
            HERE / "replay.mm", HERE / "native.mm", "-o", out / "replay")
        shutil.copy(HERE / "body.metal", out)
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
