"""Regenerate the boxed ATW app icon in every accent (developer tools: Pillow and Playwright).

Source: res/branding/tile.svg, the owner's artwork. Only its colours change per
accent; geometry and filters stay as drawn. ImageMagick and Qt SVG do not support
those filters, so Chromium renders them. In-game textures are made separately by
generate_branding.py and never use this tile.
"""
from pathlib import Path
import base64
import io
import re

from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "res"
OUT = RES / "branding/accents"
ICO_SIZES = [(s, s) for s in (16, 24, 32, 48, 64, 128, 256)]
# The icon has its own lower edge, between the button's bottom and edge colours.
ICON_EDGE = {"blue": "#2B426C", "cyan": "#214D57", "green": "#254E35", "gold": "#594218",
             "orange": "#65391D", "red": "#6C2B2B", "pink": "#672B4B", "purple": "#422C6D"}


def presets():
    """Read the presets from the launcher so there is one list of colours."""
    source = (RES.parent / "src/gui/style/accent.cpp").read_text(encoding="utf-8")
    rows = re.findall(r'\{QStringLiteral\("(\w+)"\), QStringLiteral\("\w+"\), '
                      r'0xFF(\w{6}), 0xFF(\w{6}), 0xFF(\w{6}), 0xFF\w{6}\}', source)
    if [r[0] for r in rows] != list(ICON_EDGE):
        raise ValueError("Accent presets changed; update ICON_EDGE")
    return {r[0]: ["#" + c for c in r[1:]] for r in rows}


def recolour(svg, name, top, middle, bottom):
    if name == "blue":
        return svg
    rgb = [int(top[i:i + 2], 16) / 255 for i in (1, 3, 5)]
    pale = [v + (1 - v) * 0.65 for v in rgb]
    matrix = lambda c: " ".join(f"0 0 0 0 {v:.6f}" for v in c)
    for old, new in (("#76A5FF", top), ("#4779D8", middle), ("#2F4876", bottom), ("#2B426C", ICON_EDGE[name]),
                     ("0 0 0 0 0.396078 0 0 0 0 0.584314 0 0 0 0 0.945098", matrix(rgb)),
                     ("0 0 0 0 0.807692 0 0 0 0 0.872717 0 0 0 0 1", matrix(pale))):
        if old not in svg:
            raise ValueError(f"tile.svg no longer contains {old}")
        svg = svg.replace(old, new)
    return svg


def launcher(svg, top, middle):
    """The launcher's own icon, so that nobody mixes it up with the running game: the same tile in dark, with the letters and the lower edge in
    the accent color."""
    grey = lambda v: " ".join(f"0 0 0 0 {v:.6f}" for _ in range(3))
    for old, new in (("#76A5FF", "#5A5A5C"), ("#4779D8", "#38383A"), ("#2F4876", "#242426"), ("#2B426C", middle), ('fill="white"', f'fill="{top}"'),
                     ("0 0 0 0 0.396078 0 0 0 0 0.584314 0 0 0 0 0.945098", grey(.5)), ("0 0 0 0 0.807692 0 0 0 0 0.872717 0 0 0 0 1", grey(.85))):
        if old not in svg:
            raise ValueError(f"tile.svg no longer contains {old}")
        svg = svg.replace(old, new)
    return svg


def main():
    from playwright.sync_api import sync_playwright
    OUT.mkdir(parents=True, exist_ok=True)
    svg = (RES / "branding/tile.svg").read_text(encoding="utf-8")
    check = (RES / "ui/inputs/check-on.svg").read_text(encoding="utf-8")
    with sync_playwright() as p:
        browser = p.chromium.launch()
        page = browser.new_page(viewport={"width": 1024, "height": 1024})
        def draw(drawing):
            uri = "data:image/svg+xml;base64," + base64.b64encode(drawing.encode()).decode()
            page.set_content(f'<style>body{{margin:0}}img{{display:block;width:1024px}}</style><img src="{uri}">')
            page.locator("img").evaluate("i => i.decode()")
            return Image.open(io.BytesIO(page.screenshot(omit_background=True))).convert("RGBA")

        for name, (top, middle, bottom) in presets().items():
            own = draw(launcher(svg, top, middle))
            own.resize((256, 256), Image.Resampling.LANCZOS).save(OUT / f"{name}-launcher.png", optimize=True)
            icon = draw(recolour(svg, name, top, middle, bottom))
            icon.resize((256, 256), Image.Resampling.LANCZOS).save(OUT / f"{name}.png", optimize=True)
            icon.save(OUT / f"{name}.ico", sizes=ICO_SIZES)
            if name == "blue":
                icon.save(RES / "branding/atw.icns", sizes=[(s, s) for s in (16, 32, 64, 128, 256, 512, 1024)])
                for ico in ("icon-launch.ico", "minecraft.ico"):
                    icon.save(RES / ico, sizes=ICO_SIZES)
                own.save(RES / "branding/atw-launcher.icns", sizes=[(s, s) for s in (16, 32, 64, 128, 256, 512, 1024)])
                for ico in ("icon.ico", "icon-config.ico"):
                    own.save(RES / ico, sizes=ICO_SIZES)
            else:
                # Light, middle and dark rows of the list check mark.
                shade = lambda other, t: "#" + "".join(
                    f"{round(int(middle[i:i + 2], 16) * (1 - t) + int(other[i:i + 2], 16) * t):02X}" for i in (1, 3, 5))
                (RES / f"ui/inputs/check-on-{name}.svg").write_text(
                    check.replace("#4779D8", middle).replace("#5487E4", shade(top, 0.28)).replace("#33599F", shade(bottom, 0.65)),
                    encoding="utf-8", newline="\n")
        browser.close()
    print(f"Generated {len(ICON_EDGE)} app icons")


if __name__ == "__main__":
    main()
