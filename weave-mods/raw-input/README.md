# RawInput

Reads the mouse directly in 1.8.9, so the system's pointer speed and acceleration do not change the aim. A rebuild for Weave 1.4.1 of koxx12dev's RawInput 1.0.1, made from the installed jar with a
decompiler and checked against its code, because no matching source was found. Tryflle's RawInput-Weave 2.0 is another mod.

## Windows

A thread polls the mouse through JInput, which Minecraft brings along, once a millisecond. The first mouse that moves is taken. `/rescan` or "Find again" on the menu page looks once more, but only at
what JInput knew when the game started, so a mouse plugged in later may stay unknown.

`RawMouseHelper` takes the place of Minecraft's `MouseHelper`. The rules it keeps, each for a fault that was there:

- **One source per frame, never both added.** While no raw mouse is chosen, Minecraft's own reading counts. Without that the camera stood still.
- **Minecraft's reading is emptied in every frame**, or what piled up there would play back at the next change of source.
- **Both axes travel as one packed number** (`MouseDeltaAccumulator`). With two counters a movement could be lost or split between frames.
- **A change of source costs one frame of movement, and a newly chosen mouse its first poll:** that poll can reach back to before the change.
- `/rescan` and a failed poll throw away what was still on its way.
- `sourceLock` guards the change of source. Never hold it while polling, or while calling LWJGL, Minecraft or the chat.
- Movement made in a menu does not count. The polling thread reads `Minecraft.currentScreen` for this, without a lock: a tick's copy would miss menus that open in between.

Sensitivity, inverted Y, smooth camera, focus and buttons stay Minecraft's.

## Linux and the Mac

- **Linux:** `LinuxMouseHelper` reads raw motion from X11's XInput 2 through Minecraft's JNA (`LinuxRawMotion`), as Minecraft does since 1.13. Xwayland passes it on while the game holds the pointer. Until the
  first raw movement, and when it stops while Minecraft still sees the mouse move, Minecraft's reading counts. The log says `Reading raw mouse movement` once it works. There is nothing to rescan.
- **Mac:** the mod does nothing. `macInputContinuity` in `config/settings.json` tries `MacContinuityMouseHelper`; it is off because it was never tried with a real mouse.

## Test

`./scripts/build_mods.ps1 -Modules raw-input` ([MODS.md](../../MODS.md)). The tests cover lost and repeated movement, both axes under load, change of source, rescan and menus, without a mouse. No test can feel the
aim: after a change play with a real mouse, with quick turns, menus, another window in front, and the mouse unplugged. No gain in frame rate, ping or delay is claimed.

Why each rule is there: [change of source](../../docs/archive/PVP_RAWINPUT_CONTINUITY.md), [the first poll](../../docs/archive/PVP_RAWINPUT_FIXES_1.md),
[both axes](../../docs/archive/MULTIPLAYER_INPUT_IMPLEMENTATION.md).
