"""Keeps the documentation in order: links lead somewhere, every guide is on the map, and what agents always read stays short."""

import re
import subprocess
import unittest
from pathlib import Path
from urllib.parse import unquote

ROOT = Path(__file__).resolve().parents[2]
ARCHIVE = "docs/archive/"
LINK = re.compile(r"\]\(([^)\s]+)\)|(?:src|href)=\"([^\"]+)\"")


def documents():
    listed = subprocess.run(["git", "ls-files", "-co", "--exclude-standard", "*.md"], cwd=ROOT, check=True, capture_output=True, text=True, encoding="utf-8").stdout
    return [name for name in listed.splitlines() if (ROOT / name).exists() and not name.startswith(ARCHIVE)]


def text(name):
    return (ROOT / name).read_text("utf-8")


def headings(name):
    """The anchors GitHub makes."""
    found, inside = set(), False
    for line in text(name).splitlines():
        inside ^= line.startswith("```")
        if not inside and re.match(r"#+ ", line):
            title = re.sub(r"\[([^]]*)\]\([^)]*\)", r"\1", line.lstrip("#").strip()).lower()
            found.add(re.sub(r"[^\w\- ]", "", title).replace(" ", "-"))
    return found


def links(name):
    for match in LINK.finditer(text(name)):
        target = match[1] or match[2]
        if not re.match(r"[a-z]+:", target):
            yield target


class DocsTest(unittest.TestCase):
    def test_links_lead_somewhere(self):
        for name in documents():
            for target in links(name):
                path, _, anchor = target.partition("#")
                file = (ROOT / name).parent / unquote(path) if path else ROOT / name
                with self.subTest(f"{name}: {target}"):
                    self.assertTrue(file.exists())
                    if anchor and file.suffix == ".md" and "/archive/" not in file.as_posix():
                        self.assertIn(anchor, headings(file.resolve().relative_to(ROOT).as_posix()))

    def test_every_guide_is_on_the_map(self):
        mapped = {((ROOT / "docs") / target.partition("#")[0]).resolve() for target in links("docs/README.md")}
        for name in documents():
            if name.startswith("docs/") and name != "docs/README.md":
                with self.subTest(name):
                    self.assertIn((ROOT / name).resolve(), mapped)

    def test_what_agents_always_read_is_short(self):
        for name in documents():
            if Path(name).name in ("AGENTS.md", "CLAUDE.md"):
                with self.subTest(name):
                    self.assertLessEqual(len(text(name).split()), 600)

    def test_code_names_documents_that_exist(self):
        found = subprocess.run(["git", "grep", "-noE", r"\b(docs|weave-mods|branding)/[A-Za-z0-9_/.-]+\.md\b", "--", ":!*.md"], cwd=ROOT, capture_output=True, text=True, encoding="utf-8").stdout
        for line in found.splitlines():
            file, _, target = line.split(":", 2)
            with self.subTest(f"{file}: {target}"):
                self.assertTrue((ROOT / target).exists())


if __name__ == "__main__":
    unittest.main()
