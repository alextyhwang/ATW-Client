# ATW Low Ping Feel

Makes a server feel nearer than it is in 1.8.9. Always on, with a card in the menu that says what it does and nothing to set: each part
decides by itself when it is of use.

| Part | What it does | When |
| --- | --- | --- |
| `Input` | Reads the mouse and keyboard again after the sleep of an FPS limit, as newer versions do | With an FPS limit; not on the Mac |
| `Press` | A click counts for the player who was under the crosshair when it was made, not for who is there at the next tick | Only if Minecraft 1.8.9 itself could have made the hit: the yaw of the last tick and the pitch of this one, within 3 blocks, no wall |
| `Hits` | The red flash of a hit at once | Only for hits that are sure to count, on a server that has confirmed at least 5 in a row and missed at most one of the last 25 |
| `Count` | The number of blocks in the hand does not jump back while placing fast | Always |
| `Throws` | Pearls, snowballs, eggs, rods and arrows leave the hand at once, as a picture until the server's own is there | Off by itself where the server never answers them |

Nothing is sent that Minecraft would not send, and nothing at another moment. Only `Press` changes what is sent: a hit in place of a miss.
Damage, health, knockback, death and the hurt sound come from the server alone.

**The ping** (`Ping`) is worked out from the server's answers to hits, because the number of the tab list starts at 0 and is sent every half minute.
Some servers do two ticks at once every 100 ms; that is found out the same way.

**Checked** on December 24, 2026 against PaperSpigot 1.8.8 with Grim 2.3.75 on the same computer, through a relay that adds delay. Never on a public server.
Numbers: [SPEED_LOG.md](../../docs/SPEED_LOG.md).

For tests: `-Datw.feel.off=input,press,hits,count,throws` switches parts off, `-Datw.feel.log=true` writes down every hit. `gradlew driverJar` builds the
test driver, which never belongs into a package somebody plays with.
