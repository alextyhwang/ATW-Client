# Crash help

When the game ends by itself, a window says what probably stopped it, one line of what to do, and offers to go on. It is part of `atw-launch`, so it works from the desktop icon and from the
launcher, while starting and after hours of playing.

| Part | Where |
| --- | --- |
| When, and which button does what | `src/launch/crashhelp.*`, `helpAfterCrash` in `src/apps/launch_main.cpp` |
| Was it a crash, and why | `src/launch/crashreport.*` |
| Which mod a class, a mixin or an id belongs to | `src/launch/modjars.*`, also for jars inside jars |
| What may leave the PC | `src/launch/reportcleaner.*` |
| The window | `src/gui/widgets/crashdialog.*`, one of our [dialogs](UI_DESIGN.md#dialogs) |

## When there is a window

First come the automatic second tries (Weave's startup, the class cache). Then there is a window if the game left one of these:

- a crash report of the last two minutes, and it did not end with code 0. A report about "Client shutdown" is the game's own watchdog while closing and does not count.
- Java's own file, `hs_err_pid<pid>.log` in Lunar's `offline/multiver`
- Fabric's message about the mods, or an exception that ended the start
- any code but 0, 1 and -1

There is none when the game wrote `quit` (Quit, Alt+F4, X), when Windows is closing, or for code 1 or -1 without a trace, which is how the Task Manager and PowerShell end a program. On Linux and the Mac
SIGKILL and SIGTERM are no crash either.

A mod that fails in its Fabric entry point does not stop the game: Lunar logs it and goes on. So such a mod is no use for testing this.

## Why it stopped

In this order: Fabric's message, the crash report, Java's file, the marker of the shaders, the end of the log.

- Inside an exception, what it says (Fabric's `provided by`, the mixin config, a class that could not be loaded) counts more than the classes it passed, and the last "Caused by" more than what followed from it.
- Methods that mods put into the game's classes carry their id: `handler$abc000$modid$name`.
- When Fabric says that two mods do not go together, the one the player added is named, not the one ATW brings.
- Known causes have their own sentence: memory of the game and of the PC, graphics driver, shaders, a mod for another Minecraft or Java, a missing or wrong other mod, programs that draw over the game,
  damaged files, Java arguments.
- Everything is "probably". Without a clue it is "We don't know why".
- The marker of the shaders (`kShaderMarker`) names the pack that was being loaded, unless another mod is clearly the cause. Crash help only reads it; how it works is in
  [SHADERS.md](SHADERS.md#when-a-pack-takes-the-game-down).

## The window and its ways on

One sentence, the mod with its 48 px picture, name and file, one line of what to do. The way on is the blue button at the right, Copy report is quiet at the left.

- **Start without it** uses `GameMods`, so the Mods page and the Mods tab turn the mod on again. The player's mods that need it stay off too. A library, ATW's mod or Fabric API is never offered.
- **Try again** starts the same way, with the opening. The sign-in is renewed first if it is too old.
- **Start with ATW's mods only** is offered when nothing is known. That one start uses a folder of its own (`data/tmp/atw-mods-only`) and no class cache, so the player's mods and the next start stay as they
  were. Its words are too long for the footer, so the button has a row of its own.
- **Copy report** is the only way a report leaves the PC. Java's file goes in by a list of allowed lines, because it holds memory and the command line.

1.8.9 has the sentence, the report and Try again: its mods are ours.

## Tests

`scripts/tests/crashreport_test.cpp` and `reportcleaner_test.cpp` need no game. `scripts/tests/crash-files` has reports of real crashes, made with the mods in
[`scripts/tests/crash-mods`](../scripts/tests/crash-mods/README.md) and cleaned by "Copy report". Add one for every new kind of crash.
