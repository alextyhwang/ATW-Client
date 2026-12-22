# ATW Safe Walk

Press **K** in game or run `/safewalk` to toggle. Use `/safewalk on`,
`/safewalk off` or `/safewalk status` for explicit control. Safe Walk starts
off on each launch. The shortcut ignores typing in menus and chat. The client
menu (Right Shift, then Mods) has the same switch and lets you change the key,
which is kept in `<package>/data/home/.weave/atw-safe-walk.json`.

While walking on the ground, Minecraft's own 1.8.9 sneak edge check limits
horizontal movement at unsupported edges. The hook extends just that check
for the local player. Normal walking speed and actual sneak input still come
from Minecraft. Jump to cross the edge. Flight, riding, spectating and
airborne movement bypass the added check.

Safe Walk changes only the branch into the ledge check. Minecraft also uses
the original grounded sneak flag for footsteps, walking distance and block
callbacks, so the hook leaves that flag intact. If the movement method has
no matching branch or several candidates, the hook leaves movement alone.

Safe Walk sends no packets of its own. Minecraft still reports the resulting
position to multiplayer servers, which can correct it. To investigate a
snapback, compare the same ledge with Safe Walk off, with manual sneak, and
with Safe Walk on. Each toggle or explicit on/off command starts a new
counter. Use `/safewalk status` before the next toggle to read it. The
first status also starts a count if needed. The client logs the mode and
numbered server position/look events without coordinates. These include
teleports and spawn changes, so compare timestamps with server logs.

Build and test with PowerShell 7 from the checkout root using
`./scripts/build_mods.ps1 -Modules atw-safe-walk`. Add `-Install` to refresh
the two seed copies. The tests inspect the real mapped movement method,
verify its transformed stack and exercise the toggle and movement exceptions.
