# ATW Client

A launcher (Qt/C++) and mods for Lunar Client: Minecraft 1.8.9 and newer versions, on Windows, Linux and the Mac.

**Goal:** someone who knows nothing about Minecraft or mods starts ATW and gets the fastest, best setup for their computer. So defaults are good and ask nothing, words are few and simple, and
the launcher and the game offer the same things. People who know mods can add their own.

## Before you change something

1. Find your task in [docs/README.md](docs/README.md) and read that one guide. New here: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) first.
2. For anything a player sees, read the [design rules](docs/UI_DESIGN.md#design-rules).
3. For a new idea about speed, look into [docs/SPEED_LOG.md](docs/SPEED_LOG.md): it may have been tried.

`docs/archive/` holds old reports. They are no tasks and no rules.

## Rules

- **The repository is public.** Keep out: Minecraft's and Lunar's files, packs, finished packages, accounts, tokens, private settings, the server's address and the word in the download line,
  and paths or names of people. Logs and Java's command line can contain a session token: filter them before you show or save them.
- **Test offline.** Test games never join, list or ping Hypixel or another public server. Opening Multiplayer pings the saved servers, so test packages have an empty list. Turn the sound off.
- **Test in a package of your own.** Leave the packages people play with, their saved accounts and the global `~/.lunarclient`, `~/.weave` and `.minecraft` alone.
- **Test what the change touches.** 1.8.9, 1.21.11, 26.3 and 26.4.1 stand for all versions. A mod for speed is on by default only after it was measured and found stable.
- **Shared code first.** Files in `weave-mods/` can be compiled into the newer versions too (`SHARED` in `modern/build.py`): then build both.
- Lunar's sign-in, account checks, paid cosmetics and Mojang's list of blocked servers stay as they are.
- A release goes out only when Alex says so: [docs/RELEASE.md](docs/RELEASE.md).

## Documentation

A change of behaviour changes its guide in the same commit. Each fact stands in one guide; others link to it. A guide says how things are now, why, and which traps there are: no history, no diary.
Trials for speed go into the speed log. Code says for itself what it does. `python scripts/tests/test_docs.py` checks links, the map and the length of this file.
