# ATW Rebrand

Supplies ATW logos after user resource packs through a single hook on
`SimpleReloadableResourceManager.reloadResources`. The input pack list is
copied; one branding layer is appended, replacing only known Lunar logo assets.
The hook runs during resource reload, with no per-frame cost. The old
GuiScreen fallback hook is inactive.

Assets come from `res/lunar-overrides`, copied under the mod's unique
`atw-branding/` resource prefix at build time. Native packaging also brands the
early splash and display strings before Weave starts; see
[branding](../../docs/BRANDING.md). ## Log hygiene

Two load-time hooks each remove one vanilla log statement:

- `SessionLogRedactionHook` logs `<redacted by ATW>` instead of the access
  token in Minecraft's "(Session ID is ...)" line. The session is untouched.
- `ItemEntityLogHook` drops `EntityItem.getEntityItem`'s "Item entity N has no
  item?!" ERROR, which Hypixel triggered 771 times in a 30-minute session from
  the render path. The stone placeholder it returns is unchanged.

If a pattern is not found (for example, a Lunar change), the hook leaves the
class alone. Set `ATW_NAMED_JAR` to Weave's mcp-named 1.8.9 cache jar to also
test both hooks against the real classes.

Build/test/install with
`scripts/build_mods.ps1 -Modules atw-rebrand -Install` (PowerShell 7, Java 17).
