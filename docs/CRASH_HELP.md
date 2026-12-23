# Crash help

When the game ends by itself, a window says what probably stopped it, one line of what to do, and offers to go on. It is part
of `atw-launch`, so it works from the desktop icon and from the launcher, while starting and after hours of playing.

| Part | Where |
| --- | --- |
| When, and which button does what | `src/launch/crashhelp.*`, `helpAfterCrash` in `src/apps/launch_main.cpp` |
| Was it a crash, and why | `src/launch/crashreport.*` |
| Which mod a class, a mixin or an id belongs to | `src/launch/modjars.*`, also for jars inside jars |
| What may leave the PC | `src/launch/reportcleaner.*` |
| The window | `src/gui/widgets/crashdialog.*`, on `SetupDialog` |

## When

First come the automatic second tries (Weave's startup, the class cache). Then there is a window if the game left a crash report of
the last two minutes and did not end with code 0, or left Java's own file (`hs_err_pid<pid>.log` in Lunar's `offline/multiver`), Fabric's message
about the mods, an exception that ended the start, or any code but 0, 1 and -1.

No window: the game wrote `quit` (Quit, Alt+F4, X), code 0, Windows is closing, or code 1 or -1 without a trace, which is how the Task Manager
and PowerShell end a program. On Linux and the Mac being ended by SIGKILL or SIGTERM is no crash either. A crash report about "Client shutdown" is the game's own watchdog while closing, so it does not count. A mod that fails in
its Fabric entry point does not stop the game: Lunar logs it and goes on.

## Why

In this order: Fabric's message, the crash report, Java's file, the marker of a shader look, the end of the log. Inside an exception, what it says
(Fabric's `provided by`, the mixin config, a class that could not be loaded) counts more than the classes it passed, and the last "Caused by" more than what
followed from it. Methods that mods put into the game's classes carry their id (`handler$abc000$modid$name`).
When Fabric says that two mods do not go together, the one the player added is named, not the one ATW brings.
Known causes have their own sentence: memory of the game and of the PC, graphics driver, shader look, a mod for another Minecraft or
Java, a missing or wrong other mod, programs that draw over the game, damaged files, Java arguments. Everything is "probably"; without a clue
it is "We don't know why".

## Going on

- **Start without it** uses `GameMods`, so the Mods page and the Mods tab turn the mod on again. The player's mods that need it stay off too. A
  library, ATW's mod or Fabric API is never offered.
- **Try again** starts the same way, with the opening. The sign-in is renewed first if it is too old.
- **Start with ATW's mods only** is offered when nothing is known. That one start uses a folder of its own (`data/tmp/atw-mods-only`) and no class
  cache, so the player's mods and the next start stay as they were.
- **Copy report** is the only way a report leaves the PC. Java's file goes in by a list of allowed lines, because it holds memory and the command line.

1.8.9 has the sentence, the report and Try again: its mods are ours.

## Shader looks

The Shaders page writes `atw-shader-loading` into the version's game folder (1.8.9: beside its options) before a look is built, with the pack's file in
the first line and the name to show in the second, and removes it once the look was drawn for a moment. If the game ends in between, crash help names the look, unless another mod is clearly the cause. It only reads the file; the next start
switches shaders off. The name is `kShaderMarker` in `crashreport.h`.

## Tests

`scripts/tests/crashreport_test.cpp` and `reportcleaner_test.cpp` need no game. `scripts/tests/crash-files` has reports of real crashes, made with
the mods in [`scripts/tests/crash-mods`](../scripts/tests/crash-mods/README.md) and cleaned by "Copy report". Add one for every new kind of crash.
