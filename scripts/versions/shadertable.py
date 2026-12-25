"""Which shader looks are offered on which version and renderer, and what is missing, as a Markdown table from res/shader-looks.json.

python scripts/versions/shadertable.py
"""
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
LOOKS = json.loads((ROOT / "res/shader-looks.json").read_text("utf-8"))["looks"]
VERSIONS = ["1.8.9"] + sorted(json.loads((ROOT / "scripts/versions/versions.json").read_text("utf-8")), key=lambda v: [int(p) for p in v.split(".")])
SHORT = {"mellow": "Me", "makeup": "Ma", "reimagined": "Re", "unbound": "Un", "bsl": "BSL"}
# Seen to fail, from docs/SHADERS.md: (version, renderer) and the looks. Everything else that is missing was not looked at.
BROKEN = {("1.16.5", "opengl"): {"makeup", "mellow"}, ("1.17.1", "opengl"): {"makeup", "mellow"}, ("1.16.5", "apple"): set(SHORT)}


def number(version):
    return [int(p) for p in version.split(".")]


def cell(version, renderer):
    """The words for one place in the table."""
    if renderer == "vulkan" and number(version) < [26, 2]:
        return "zink" if version == "1.8.9" else "-"
    if renderer == "metal":
        return "Iris excluded" if number(version) >= [26, 3] else "-"
    if renderer == "vulkan" and version == "26.2":
        return "Iris ends the game"
    seen = {look["id"] for look in LOOKS if renderer in look["seen"].get(version, {})}
    broken = BROKEN.get((version, renderer), set())
    open_ = set(SHORT) - seen - broken
    words = ["all 5" if len(seen) == len(SHORT) else " ".join(SHORT[i] for i in SHORT if i in seen)]
    words += ["broken: " + ("all" if len(broken) == len(SHORT) else " ".join(SHORT[i] for i in SHORT if i in broken))] if broken else []
    words += ["not looked at" + ("" if len(open_) == len(SHORT) else ": " + " ".join(SHORT[i] for i in SHORT if i in open_))] if open_ else []
    return ", ".join(w for w in words if w)


def main():
    renderers = ["opengl", "vulkan", "apple", "metal"]
    rows = {}
    for version in VERSIONS:
        cells = [cell(version, r) for r in renderers]
        if version == "1.8.9":
            cells[1] = "all 5 (Zink)" if all("zink" in look["seen"].get(version, {}) for look in LOOKS) else "Zink: some"
        rows.setdefault(tuple(cells), []).append(version)
    print("| Versions | OpenGL (Windows, Linux) | Vulkan (Windows, Linux) | OpenGL (Mac) | Metal (Mac) |\n| --- | --- | --- | --- | --- |")
    for cells, versions in rows.items():
        print(f"| {', '.join(versions)} | {' | '.join(cells)} |")


if __name__ == "__main__":
    main()
