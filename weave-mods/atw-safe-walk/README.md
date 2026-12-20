# ATW Safe Walk

Press **K** in game or run `/safewalk` to toggle. Use `/safewalk on`,
`/safewalk off` or `/safewalk status` for explicit control. Safe Walk starts
off on each launch. The shortcut ignores typing in menus and chat.

While walking on the ground, Minecraft's own 1.8.9 sneak edge check limits
horizontal movement at unsupported edges. The hook extends just that check
for the local player. Normal walking speed and actual sneak input still come
from Minecraft. Jump to cross the edge. Flight, riding, spectating and
airborne movement bypass the added check.

Build and test with PowerShell 7 from the checkout root using
`./scripts/build_mods.ps1 -Modules atw-safe-walk`. Add `-Install` to refresh
the two seed copies. The tests inspect the real mapped movement method,
verify its transformed stack and exercise the toggle and movement exceptions.
