"""Custom item textures of the modern mod: matching and models, without Minecraft.

Needs a JDK 17 or newer (javac on PATH or JAVA_HOME) and Gson: a jar named in GSON_JAR, or one below build/.
"""
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).parents[2]
CIT = ROOT / "modern/src/main/java/com/atw/modern/cit"


def tool(name):
    home = os.environ.get("JAVA_HOME")
    return shutil.which(name, path=os.path.join(home, "bin")) if home else shutil.which(name)


def gson():
    named = os.environ.get("GSON_JAR")
    return Path(named) if named else next((p for p in (ROOT / "build").rglob("gson-*.jar") if "sources" not in p.name), None)


@unittest.skipUnless(tool("javac") and gson(), "no JDK or Gson")
class CitRules(unittest.TestCase):
    def test_rules(self):
        import sys
        sys.path.insert(0, str(ROOT / "modern"))
        import build
        with tempfile.TemporaryDirectory() as temp:
            sources = []
            for name in ("Words", "Rule", "Legacy", "Maker"):
                target = Path(temp, name + ".java")
                target.write_text(build.preprocess((CIT / (name + ".java")).read_text("utf-8"), 12101, name), "utf-8")
                sources.append(str(target))
            sources.append(str(Path(__file__).with_name("CitRulesTest.java")))
            subprocess.run([tool("javac"), "-encoding", "UTF-8", "-cp", str(gson()), "-d", temp, *sources], check=True)
            run = subprocess.run([tool("java"), "-cp", os.pathsep.join([temp, str(gson())]), "com.atw.modern.cit.CitRulesTest"], capture_output=True, text=True)
            self.assertEqual(run.returncode, 0, run.stderr[-2000:])


if __name__ == "__main__":
    unittest.main()
