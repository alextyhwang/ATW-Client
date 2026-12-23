"""names.py CACHE JAVA_HOME VERSION...: the game in Mojang's names (26.1 and newer already use them)."""
import concurrent.futures as cf, os, subprocess, sys
from pathlib import Path

cache, java = Path(sys.argv[1]), Path(sys.argv[2])
tools = os.pathsep.join(str(p) for p in (cache / "tools").glob("*.jar") if not p.name.startswith("intermediary"))
classes = cache / "classes"
classes.mkdir(exist_ok=True)
subprocess.run([java / "bin/javac", "-nowarn", "-d", classes, "-cp", tools, Path(__file__).with_name("Remap.java")], check=True)


def one(version):
    root = cache / version
    if not (root / "client.txt").exists() or (root / "named.jar").exists():
        return version + " ready"
    r = subprocess.run([java / "bin/java", "-Xmx2g", "-cp", f"{classes}{os.pathsep}{tools}", "Remap", "named", root / "client.jar", root / "client.txt",
                        cache / "tools" / f"intermediary-{version}-v2.jar", root], capture_output=True, text=True)
    return f"{version} {'named' if r.returncode == 0 else 'FAILED ' + r.stderr[-900:]}"


with cf.ThreadPoolExecutor(4) as pool:
    for line in pool.map(one, sys.argv[3:]):
        print(line, flush=True)
