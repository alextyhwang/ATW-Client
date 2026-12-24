# Crash test mods

Small mods that break the game on purpose, to see what [crash help](../../../docs/CRASH_HELP.md) (`src/launch/crashreport.*`) says. They belong to
no package. Only for a test package of your own, offline.

```
python scripts/tests/crash-mods/build.py --version 1.21.11 --out FOLDER --loader fabric-loader.jar --mixin sponge-mixin.jar
python scripts/tests/crash-mods/build.py --version 1.8.9 --out FOLDER --weave Weave-Loader-Agent-1.4.1.jar api-v1_8-1.4.1.jar
```

It needs a JDK 17 or newer (`JAVA_HOME` or `javac` on the PATH) and writes one jar per mod. Put one into
`data/games/<version>/mods` (1.8.9: `data/home/.weave/mods`), start, and take it out again.

| Jar | What it does | What crash help should say |
| --- | --- | --- |
| `crash-start` | throws while the game starts | Crash Test Start |
| `crash-entry` | throws in Fabric's entry point | nothing: Lunar logs it and starts without the mod |
| `crash-mixin` | throws inside its mixin | Crash Test Mixin |
| `crash-misfit` | its mixin does not find its place | does not seem to fit this Minecraft |
| `crash-library` | needs a mod that is not there | needs the mod atw-crash-missing |
| `crash-version` | is made for Minecraft 1.20.1 only | made for another Minecraft version |
| `crash-java` | classes for a newer Java | needs a newer Java |
| `crash-world` | throws five seconds after entering a world | Crash Test World |
| `crash-memory` | fills the memory while the game starts | out of memory |
| `crash-stop` | stops Java hard | Crash Test Stop |
| `crash-damaged` | half a file | the file is damaged |
| `crash-loop` | never finishes starting | nothing: no window |
| `crash-classic` | 1.8.9: throws in the menu | no mod named, the report is there |
