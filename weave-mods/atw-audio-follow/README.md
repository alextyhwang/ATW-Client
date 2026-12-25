# ATW Audio Follow

Moves Minecraft's sound to Windows' current default output, for example from speakers to AirPods. Minecraft 1.8.9 keeps the device it opened at the start and goes silent when that one is gone. Optional: not in the default
build set, and only for Windows.

Every fifth tick it looks at two signs:

- **AirSwitch wrote its file**, `%ProgramData%\AirSwitch\output-changed`, with a newer time than the last one seen. Without AirSwitch a change of the default output alone is not noticed. The path comes from the
  variable `ProgramData`, because the launcher points `user.home`, `APPDATA` and `LOCALAPPDATA` into the package. What is there at the start does not count.
  A thread of its own asks for the time four times a second, because Windows can take longer for it than the rest of a tick.
- **The device is gone**: OpenAL's `ALC_CONNECTED` says 0. Without that extension, or after an error, this sign stays quiet.

Then only the sound system is loaded anew (`sndManager.reloadSoundSystem()`, made reachable by an access widener). If that cannot be linked, all sounds are (`onResourceManagerReload`). At most once in 3 seconds; a sign
that comes earlier waits. While a reload runs the device is not asked, because OpenAL is being opened on another thread. Each reload writes one `[ATW Audio Follow]` line with its reason.

There are no hooks and nothing happens per frame. `ReloadPolicy` and `SignalFile` decide without the game, and the tests cover them.

`./scripts/build_mods.ps1 -Modules atw-audio-follow` builds and tests; `-Install` as in [MODS.md](../../MODS.md).
