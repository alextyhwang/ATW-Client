# Resource packs

Which packs a version uses, the ATW pack for the newer versions, and custom item textures. The Packs pages of the launcher and the game, and how a pack is judged,
are in [SHARED_PAGES.md](SHARED_PAGES.md#packs).

The launcher's Packs tab and the game's Packs page show the packs of the chosen version. The version's format comes from the game itself (`packFormat` in the
catalog). Newer games write `file/<name>` and accept a range of formats; `packselection.cpp` and `packbook.cpp` in `src/core/packs` follow both ways. A new Minecraft
version needs its format in `packversion.cpp`, for the words in the list.

While a ZIP or folder is dragged over the launcher list, a dashed accent frame marks the drop target. When several files are added, each refused file keeps its own
short error sentence so its name remains visible.

## The ATW pack for newer versions

1.8.9 starts with the private "ATW's Pack". `scripts/versions/pack/` turns that ZIP into an interface pack for each other version; blocks stay Minecraft's. **The
pack and everything made from it is private: never commit it, not even a picture.**

```powershell
python scripts/versions/pack/convert.py "PACK.zip" --cache CACHE --out PACKS   # all versions in about 20 s
python scripts/versions/package.py PACKAGE --cache FILES --mods MODS --packs PACKS
```

- CACHE is the folder of `modern/tools/setup.py`. The converter reads names, layouts and the pack format from each version's own `client.jar` and refuses a file name
  the version does not know, so a new version needs no list.
- `names.py`: what pictures were renamed to, and where the single pictures of 1.20.2 sat in the old sheets.
- `paint.py`: how the pack draws. Minecraft's screens use the same few grays for panel, slot and edge everywhere. A screen the pack never had is redrawn from those
  as lines (like the pack's crafting table) or as dark panels (chest, inventory). Where a screen still looks as in 1.8.9, the pack's own pixels are used.
- Two things differ from 1.8.9 so that everything can be read: screens made of lines have a light dark ground, and their titles are light (`assets/atw/look.json`,
  read by `TitleMixin`; other packs keep dark titles).
- Until 1.21.1 Minecraft draws most screens without transparency. With the pack on, `ClearScreenMixin` turns it on.
- `--extras glass,mobs,sky` also adds the pack's connected glass (Continuity draws it), random mobs (Entity Texture Features) and sky under
  `assets/minecraft/optifine`. The first two mods are among the [speed mods](SPEED_MODS.md). The sky needs a mod we do not bring (Nuit with Nuit Interop, or
  Skyboxify on 1.21.3 and 1.21.5 to 1.21.10) and is 15 MB a version.
- Left out: the pack's language file, blocks, chests, and mobs whose model unfolds differently today.
- The launcher turns the pack on at the first start of a version (`PackSelection::applyDefault`). A saved list, even an empty one, is a choice and stays.

Test: `scripts/tests/test_pack_convert.py` (needs Pillow, no Minecraft files).

## Custom item textures

`modern/.../cit/` gives every newer version the custom item textures of MCPatcher and OptiFine, for any pack with `assets/minecraft/{mcpatcher,optifine}/cit`. On
1.8.9 OptiFine does it.

- When packs load, `Maker` turns each rule into an ordinary item model in a small pack in memory (`CitPack`), and the game bakes it like its own, whatever the
  renderer.
- `Cit.find` then only picks the model: by item first, and the answer stays on the stack until its name, lore, damage, count or enchantments change.
- Names and lore are turned back into text with color codes, because rules are written for that. Old names, numbers and damage values go through the tables Minecraft
  itself uses to update old worlds.
- Until 1.21.3 the game has to be told which models to bake (`CitBakeMixin`). Ours go in after its own items: Fabric's loader gets ready somewhere at the start of
  that list, at another place in each version, and turns earlier models into the pink and black one.
- A rule with only a picture also works on blocks, which OptiFine 1.8.9 ignores.

Supported: `items`/`matchItems`, `damage`, `stackSize`, `enchantmentIDs`, `enchantmentLevels`, `nbt.display.Name`, `nbt.display.Lore` (plain, `pattern:`,
`ipattern:`, `regex:`, `iregex:`, `!`), `weight`, `texture`, `texture.<name>`, `model`. Not supported: `type=armor`, `type=enchantment`, other `nbt.` rules,
`damageMask`, `hand`; such a rule is left out and named in the log.

Test: `scripts/tests/test_cit_rules.py` (needs a JDK and Gson, no Minecraft files). In the game the driver's `cit` and `citsprites`.
