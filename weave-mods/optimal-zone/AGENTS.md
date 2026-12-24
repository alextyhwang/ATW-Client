# Rules for changing Overlay

What the parts are and how they are switched: [README.md](README.md). Read the part you change before you edit:

- outlines, skins, name tags, the state of OpenGL: [docs/RENDERING.md](docs/RENDERING.md)
- the map's ground, colors, shadows and shader: [docs/MAP_TERRAIN.md](docs/MAP_TERRAIN.md)
- Lunar's minimap around our map: [README, One minimap](README.md#one-minimap)

Rules:

- Everything stays local: no aiming, no turning of the player, no packets. LevelHead owns the one bridge from chat packets to commands.
- What a player sees of other players stays Minecraft's own picture. Players are drawn normally once. The extra pass for hidden ones draws the plain body only, never `doRender`: that would draw armor,
  items and name tags twice.
- No boxes around players and no footprints. They were left out on purpose.
- Lunar's switch, settings and server rules count for the map. Never show ours where Lunar would hide its own, and never let Lunar's drawing or chunk collecting run beside ours.
- The map shows what the client has loaded, and nothing it had to ask or guess. Ticks collect it, frames only draw.
- `map/` imports no game class. `modern/build.py` compiles it into the newer versions: after a change there build and look at both ([The minimap](../../docs/MAP.md)).
- Put OpenGL back as it was after every pass. Inside the map's guard use plain GL calls only: Minecraft's `GlStateManager` remembers states, and a change through it that `glPopAttrib` undoes leaves
  its memory wrong.
- Every hook leaves the original code when it finds something unknown.

Build and test from the repository root in PowerShell 7: `./scripts/build_mods.ps1 -Modules optimal-zone`. `-Install` copies the jar into both runtime folders; then restart Minecraft.
