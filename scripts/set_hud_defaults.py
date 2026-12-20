"""Keep the compact Lunar counters aligned on the default HUD."""

import json
from pathlib import Path
from tempfile import NamedTemporaryFile


# Lunar stores HUD coordinates in scaled GUI units.  Keeping the row values in
# one place prevents the counters from acquiring different visual scales or
# colors as profiles are rebuilt.
HUD_SCALE = "0.90"
HUD_TEXT_COLOR = -12087831


def set_hud_defaults(package: Path) -> None:
    profile = package / "data/home/.lunarclient/settings/game/Default/mods.json"
    if not profile.is_file():
        return
    if not profile.resolve().is_relative_to(package.resolve()) or profile.is_symlink():
        raise ValueError("Lunar HUD profile must be a file inside the package")
    mods = json.loads(profile.read_text(encoding="utf-8-sig"))
    # Leave the top line for sprint/flight. The small y difference compensates
    # for Lunar's different internal baselines while keeping the rendered text
    # on one line.
    fps = mods["FPS"]
    ping = mods["PING"]
    fps.update(position="topRight", x=-40.0, y=27.0)
    fps.setdefault("options", {}).update(scale=HUD_SCALE)
    fps["options"].setdefault("backgroundColor", {})["value"] = 0
    fps["options"]["textColor"] = {"value": HUD_TEXT_COLOR}

    ping_hud = ping.get("PING_HUD", ping)
    ping_hud.update(position="topRight", x=-10.0, y=32.5)
    ping_hud.setdefault("options", {}).update(
        scale=HUD_SCALE,
        brackets=False,
        background=False,
    )
    ping_hud["options"]["textColor"] = {"value": HUD_TEXT_COLOR}

    # bottomCenterRight is tied to the screen center. The old bottomRight
    # anchor used x=-604, which put the counter left of center on smaller
    # windows and moved it farther as the width changed.
    cps = mods.get("CPS")
    if cps:
        cps.update(position="bottomCenterRight", x=-22.0, y=-50.87)
        cps.setdefault("options", {}).update(scale=HUD_SCALE)
        cps["options"]["textColor"] = {"value": HUD_TEXT_COLOR}
    encoded = json.dumps(mods, ensure_ascii=False, separators=(",", ":"))
    stream = NamedTemporaryFile("w", encoding="utf-8", dir=profile.parent, delete=False)
    pending = Path(stream.name)
    try:
        with stream:
            stream.write(encoded)
        pending.replace(profile)
    finally:
        pending.unlink(missing_ok=True)


if __name__ == "__main__":
    import argparse

    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("package", type=Path)
    set_hud_defaults(parser.parse_args().package)
