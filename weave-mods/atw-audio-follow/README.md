# ATW Audio Follow

Moves Minecraft's sound to the current Windows default output when it changes,
for example when switching between AirPods and speakers. Vanilla 1.8.9 (LWJGL2
and its bundled OpenAL Soft) keeps the device it opened at startup, or goes
silent once that device disappears.

Every fifth client tick (about 250 ms), on Weave's `TickEvent.Post` (end of
`Minecraft.runTick`, client thread), the mod checks two signals:

- **Signal file:** `%ProgramData%\AirSwitch\output-changed`, written by AirSwitch
  when the default output changes. A newer last-modified time than the one last
  seen means a switch. The path comes from the `ProgramData` environment variable
  only, because the launcher redirects `user.home`, `APPDATA` and `LOCALAPPDATA`
  into the portable folder. The time at startup is recorded without a reload.
- **Device lost:** when OpenAL is created, `ALC_CONNECTED` (`0x313`,
  `ALC_EXT_disconnect`) on the current device. Zero means the device is gone.
  Without the extension, or on any ALC error, this check stays quiet.

Either signal reloads only the sound system (`SoundHandler.sndManager.reloadSoundSystem()`,
exposed by an access widener), which reopens OpenAL on the current default.
If that field cannot be linked, it falls back to
`SoundHandler.onResourceManagerReload`. Reloads are debounced to at most one per
3 seconds; a signal that arrives inside the window is held until it opens. Each
reload logs one `[ATW Audio Follow]` line with its reason to `latest.log`.

The mod has no ASM hooks and no per-frame work. Decision logic lives in
`ReloadPolicy` and `SignalFile` and is unit-tested without the game.

Build and test from the repository root with PowerShell 7 and Java 17:

```powershell
./scripts/build_mods.ps1 -Modules atw-audio-follow
```

The jar is `build/libs/ATWAudioFollow-0.1.0-atw-weave1.4.1.jar`. Copy it into the
package's `data/home/.weave/mods` (or add `-Install` for `build/`) and restart
the game.
