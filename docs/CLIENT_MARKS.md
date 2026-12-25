# Marks of players' clients

A small picture after a player's name, above the head and in the player list, says which client they use: **A** for ATW, a moon for Lunar. An orange D for Dawn (once Feather) is built and off. ATW wins: a player on ATW gets no other
mark, although Lunar's service counts them as Lunar's. One switch for all versions, **Client badges** in Settings > General, saved as `marks` in `config/theme.json`. What other clients offer:
[research](research/client-marks.md).

**Badlion has no mark and gets none.** Its players are only told to Badlion's own client, behind its sign-in and its anti-cheat. We do not bypass those.

## How a name gets its mark

`com.atw.rebrand.marks` is compiled into both games.

1. Once a second `NameMarks` gives `Marks` the players in the list and in sight. Only ids of version 4 count: Hypixel's figures and disguises have others.
2. `Marks` decides from what is known and asks about the rest on a thread of its own.
3. A name being drawn reads one entry of a map. The mark is **a letter of a font of ours after the name**, so Minecraft places, dims and draws it with the name: no drawing of our own, nothing for each frame. It
   comes after the name because Level Head writes in front of it.

| | 1.8.9 | Newer versions |
| --- | --- | --- |
| Where | `MarkHook`: Lunar's `impl$drawLabel` and `getPlayerName` of the list | `NameTagMixin`, `PlayerListMixin` |
| The letter | page `f5` of Minecraft's unicode letters, `res/marks/page.png` | font `atw:marks`, `res/marks/row.png` |
| Lunar's players | Lunar's table of icons, which `MarkHook` reads where Lunar asks it | `LunarIcons` finds the one service with that shape in Lunar's registry |
| Lunar's own icon | gone: its question to the table is answered with no | its two settings are switched off at every start |

`python scripts/generate_marks.py` draws the pictures. Lunar's icon had become ATW's letters with the rest of its logos ([Branding](BRANDING.md#name-and-logo-inside-lunar)), which marked every Lunar player as one of ours.
For some accounts the newer Lunar shows its icon in spite of its setting (`logoAlwaysShow`); those have ATW's letters in front of the name as well.

Measured with 80 players in the open list and 19 marks: 0.05 ms longer on 1.8.9 (0.61 instead of 0.56 ms for the list); no difference on 26.4.1 (4.8 and 4.9 ms a frame).

## Who is asked

| | Who learns what |
| --- | --- |
| Lunar | nothing new: the game is told anyway, over the connection Lunar has |
| ATW, `services/marks` | our service gets the ids of the players around, and who asks if they are signed in. It stores and logs nothing |
| Dawn | gets the ids of players around without another mark, one by one, and the address of the asking computer. **Off** (`Marks.DAWN`), decided by Alex, so it is asked nothing |

With the switch off, or alone in a world, nobody is asked and nobody is told that this player is on ATW.

## Our service

`services/marks/worker.js`, a Cloudflare Worker of its own beside the one with our files, so that a fault here cannot stop a download. Without its address (`versions/marks.txt`) there are only Lunar's marks.

- **An open connection is the whole record.** The game connects when others are around and hangs up a minute after leaving. Nothing is written anywhere; a computer that goes off is forgotten after four and a half minutes.
- **Nobody can be somebody else.** The game asks Mojang for the player's certificate (`/player/certificates`, what Minecraft signs chat with): a key and Mojang's signature that it belongs to this player. It signs the
  service's nonce with it, and the service checks both with Mojang's public keys. The token goes to Mojang only. Servers' usual join check was not taken: it would get in the way of a server the player joins at the same
  moment, and Mojang has refused Cloudflare's computers there.
- **No account:** marks are seen, and this player has none.
- Answers hold ten minutes for a yes and five for a no. A question names up to 200 players. After six questions in a row there is one every 90 s at most. After a fault the pause doubles from 30 s to 30 min.

### What it may cost

Cloudflare's [free plan](https://developers.cloudflare.com/durable-objects/platform/pricing/), looked up in December 2026: 100,000 requests and 13,000 GB-s a day; 20 messages of a connection count as one request.

| At once, all day and night | Messages | As requests, with 10 connections each a day | Of the limit |
| --- | --- | --- | --- |
| 50 players | 48,000 | 2,900 | 3 % |
| 1,000 players | 960,000 | 58,000 | 58 % |

That is the most the pauses allow, with new faces every minute. The object is awake for at most 10,800 GB-s a day. Over the limit the marks of ATW are missing until midnight UTC; the server with our files is not touched,
because static files are free and without a limit.

### Test it and put it online

```powershell
node services/marks/test.mjs                    # made-up accounts, a stand-in for Mojang, nothing leaves this computer
node services/marks/test.mjs --stay ID ID ...   # keeps running for a test game
npx wrangler deploy --dry-run                   # in services/marks: checks the bundle, puts nothing online
npx wrangler deploy                             # in services/marks: by the release thread. Prints the address
python scripts/versions/package.py PACKAGE ... --marks wss://ADDRESS/v1
```

- The address is only in packages, never in the repository, a log or a report.
- It is a project of its own: name `atw-marks`, address and limits apart from the files of [DOWNLOADS.md](DOWNLOADS.md#our-server). Never deploy it from that folder, nor that one from here.
- It needs no secret and no setting. After the first deployment somebody with an account joins a server where another player on ATW is, and both look for the **A**.
- `MarksTest` checks asking, remembering and failing, `MarkHookTest` the hooks on Lunar's finished classes (`ATW_BAKED`), `MarksLiveTest` the real connection to a service that stays (`ATW_MARKS_STAY`).
- In a game: port 25619 of the [connect server](../scripts/tests/connect/README.md) has 80 players in the list, and the steps `onlunar NAMES`, `playerlist on`, `marks off` of both drivers and `marked 80` of the newer one.
  `-Datw.marks=FILE` names a file with the service's address, `-Datw.look.test=http://127.0.0.1:8798` its stand-in for Mojang, `-Datw.marks.dawn=true -Datw.marks.dawn.test=` the same address for Dawn's.
- A real sign-in cannot be tried without a player's account.
