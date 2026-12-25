# ATW Low Ping Feel

Makes a server feel nearer than it is in 1.8.9. Always on, with a card in the menu that says what it does and nothing to set: each part
decides by itself when it is of use.

| Part | What it does | When |
| --- | --- | --- |
| `Input` | Reads the mouse and keyboard again after the sleep of an FPS limit, as newer versions do | With an FPS limit |
| `Moves`, `Sizes` | Keep the movements of a fast mouse from holding up clicks and frames | Always, while playing and in every window |
| `Press` | A click counts for the player who was under the crosshair when it was made, not for who is there at the next tick | Only if Minecraft 1.8.9 itself could have made the hit: the yaw of the last tick and the pitch of this one, within 3 blocks, no wall |
| `Hits` | The red flash of a hit at once | Only for hits that are sure to count, on a server that has confirmed at least 5 in a row and missed at most one of the last 25 |
| `Count` | The number of blocks in the hand does not jump back while placing fast | Always |
| `Sparks` | Crit and sharpness particles, and the potion swirls of other players, also of invisible ones, show at every particle setting, with OptiFine's switch for potions off and at any distance | Always. Only what the server tells: hidden swirls stay hidden. What a player hides in Lunar's Particle Changer, and their own swirls, are left alone |
| `Throws` | Pearls, snowballs, eggs, rods and arrows leave the hand at once, as a picture until the server's own is there | Off by itself where the server never answers them |

Nothing is sent that Minecraft would not send, and nothing at another moment. Only `Press` changes what is sent: a hit in place of a miss.
Damage, health, knockback, death and the hurt sound come from the server alone.

**The ping** (`Ping`) is worked out from the server's answers to hits, because the number of the tab list starts at 0 and is sent every half minute.
Some servers do two ticks at once every 100 ms; that is found out the same way.

**Checked** on December 24, 2026 against PaperSpigot 1.8.8 with Grim 2.3.75 on the same computer, through a relay that adds delay. Never on a public server.
Numbers: [SPEED_LOG.md](../../docs/SPEED_LOG.md). The newer versions have `Sparks` too, in `modern/src/main/java/com/atw/modern/feature/Sparks.java`.

**A fast mouse and the clicks.** Every rate from 125 to 8,000 reports a second has to work, without a setting.

- LWJGL 2 has one line for everything the mouse does, with room for 200 events, and hands over at most 50 a tick. On the Mac and on Linux every report of the mouse is one. A mouse with 2,000 reports a
  second or more therefore kept the line full: clicks came up to half a second late, or found no place. `Moves` sits where an event wants to get into the line (`EventQueue`, the same class on every system).
- While playing no movement gets in: how far the view turns is counted apart. In a window with a pointer the newest place takes that of the one before, so one is left for every 4 ms. That is finer than a
  mouse with 125 reports, so dragging over slots misses none. A movement never passes a click, a release or the wheel, and with a button held the last one always gets through.
- On Linux LWJGL also asks the X server for the window's size five times for each movement while playing, and waits for the answers. At 8,000 a second the game stood still. `Sizes` remembers the answer for 0.1 s.
- `MovesTest` plays this through without a game.

**Particles are the first thing to be seen of a hit**, at the click itself, while the red waits for the server or for `Hits` to be sure. Minecraft drops all of them with
Particles on Minimal and a third on Decreased, also those of Lunar's Particle Changer. Without them hits seem to be late.

For tests: `-Datw.feel.off=input,press,hits,count,throws,sparks,moves` switches parts off, `-Datw.feel.log=true` writes down every hit. `gradlew driverJar` builds the
test driver, which never belongs into a package somebody plays with. On a Mac it clicks through `src/driver/mac/hand.c`, which makes real clicks of the whole
computer, with Control if asked, and moves the mouse up to 4,000 times a second (`move 2000; fight 10 6`). It clicks only where the game's own window is on top. On Linux `src/driver/linux/hand.py` does the same inside the test's own X server. `move 8000; slots` clicks, shift-clicks and drags in
the inventory, `move 8000; pages` and `rows` in our Settings, `corner` pulls the window's corner on the Mac; both count what came late or never. The driver only asks while the game has the mouse. `strike 3; control on; strike 3; control off` shows whether a click stays a hit.

`src/driver/worlds.py PORT` is a server of one player on this computer that sends its ground in the orders in which it once got lost: `go island again`, `many 50 island late`, `price turn 4`, `air 20`
([what they measure](../atw-render-boost/README.md#how-the-ground-appears)). `say line 60 0.01 12000` makes the line one of 60 ms, 1 % loss and 12 MB/s.
