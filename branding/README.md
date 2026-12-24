# ATW Client brand kit

Logo, colors, letters and pictures for things outside the programs: the GitHub page, posts, posters, new designs. The kit does not feed the build. How icons and names get into the programs is in
[docs/BRANDING.md](../docs/BRANDING.md). The rules for the look (one font, one wordmark, no pictures made by AI) are the [design rules](../docs/UI_DESIGN.md#design-rules).

![ATW Client banner](banners/readme-banner.png)

## What is here

| Path | What it is |
| --- | --- |
| [`logo/atw-wordmark-light.svg`](logo/atw-wordmark-light.svg), [`-dark`](logo/atw-wordmark-dark.svg) | ATW CLIENT, as the menus of the game draw it |
| [`logo/atw-mark-light.svg`](logo/atw-mark-light.svg), [`-dark`](logo/atw-mark-dark.svg) | The letters ATW over the blue bar, without a tile |
| [`logo/atw-icon.svg`](logo/atw-icon.svg) | The earlier icon: dark rounded tile with the blue bar |
| [`logo/png/`](logo/png/) | PNG files of all three |
| [`colors/palette.json`](colors/palette.json), [`palette.png`](colors/palette.png) | Colors with hex values and uses |
| [`banners/readme-banner.png`](banners/readme-banner.png) | 1600 x 520, top of the GitHub README |
| [`banners/social-preview.png`](banners/social-preview.png) | 1280 x 640, GitHub's social preview (Settings > Social preview) |
| [`screenshots/`](screenshots/) | Pictures of the launcher and the game, checked for public use |
| [`tools/build_kit.py`](tools/build_kit.py) | Rebuilds `logo/`, `banners/` and `palette.png` |

"Light" is white and goes on dark ground, "dark" is nearly black and goes on light ground.

**The icon the programs have today is the square raised tile** in [`res/branding/accents`](../res/branding/accents), not the one in this kit. `main-menu.jpg` in `screenshots/` and the
banners also show an earlier look. Take new pictures before using them for something new.

## Using the logo

- The name is **ATW Client**, ATW in capitals.
- Copy the letters from the SVG files; no font has them.
- The mark keeps its bar, the only color in it. Around it is free space of at least the bar's height, around the wordmark half the height of its letters.
- Scale it as a whole. No stretching, turning, outlines, gradients or glows added.
- Where a rounded box is around it already, use the mark or the wordmark, not an icon.
- Check an icon at 16 px, the size Windows and Lunar's smallest logo have.
- No Minecraft or Lunar Client logos in ATW artwork. The credits stay in the main README.

## Colors and letters

Dark, slightly warm gray with one blue accent; gray text on gray, white and blue only for what matters. `palette.json` has the values. The launcher's `AtwTheme::Color` (`src/gui/style/atwtheme.h`) is where they come from, so
change both together.

All text is in [`res/fonts/Minecraft.ttf`](../res/fonts/Minecraft.ttf). ATW, LAUNCH and CLOSE are outlined paths in `res/ui`. Set what has to look exact as paths too.

New artwork should look as if it belonged beside the launcher: a flat face, a soft inner glow and a hard darker edge below, like a Minecraft button seen in 3D.

## Adding screenshots

- Take the launcher from a scratch package without account and settings, in a neutral folder such as `C:\Users\Public\ATW Client`, so that no name or path shows.
- Take the game with F2; a capture of its window can be blank.
- **The repository is public.** Look at every picture for account names, email addresses, tokens, personal paths, chat and names of other players that are not public here already.
- PNG for flat colors, JPEG of about quality 88 and 1600 px width for the game.

## Making something new

1. Put it in `branding/proposals/<yyyy-mm-dd>-<short-name>/` with a short README: what changed and why. SVG masters, and PNG previews on `#252526` and on white, icons at 16, 32 and 256 px.
2. Show it at its real sizes: a 16 and 32 px icon, the 34 px tiles in the launcher's title bar, the main menu.
3. Leave `res/` and the scripts alone until the owner approves. A new color is part of a proposal and says which one it replaces.
4. After approval change the sources in `res/`, run the script [docs/BRANDING.md](../docs/BRANDING.md#icons) names for them and `python branding/tools/build_kit.py`, look at the results, and do the checks there.

`build_kit.py` needs Python 3 with Pillow and ImageMagick 7 (`magick`) in PATH. It overwrites everything it makes.
