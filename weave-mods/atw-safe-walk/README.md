# ATW Safe Walk

Stops the player at the edge of a block, as sneaking does, at normal speed. **K** or `/safewalk [on|off|status]` switches it. It is off at every start. The menu page has the same switch and the key, which is all
that is kept (`.weave/atw-safe-walk.json`).

Jumping crosses the edge. Flying, riding, spectating and being in the air are left alone.

## The hook

`LedgeHook` changes one read in `Entity.moveEntity`: the flag "on the ground and sneaking" just before Minecraft's own edge check. The same flag is read once more for footsteps, walking distance and
block effects. That second read must stay as it is, or walking would count as sneaking. With no matching place, or more than one, nothing is changed and the log says so.

The mod sends nothing. Minecraft reports the position that comes out, as always, and a server may correct it.

## When a server pulls the player back

Compare the same edge with Safe Walk off, with real sneaking and with Safe Walk on. Every switch starts a new count, so read `/safewalk status` before the next one. The log numbers each position the server sets, without
coordinates. Teleports and respawns count too, so compare the times.

`./scripts/build_mods.ps1 -Modules atw-safe-walk` builds and tests ([MODS.md](../../MODS.md)). The tests run the hook on Minecraft's real method.
