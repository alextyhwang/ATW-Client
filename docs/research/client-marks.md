# How clients know who else uses them

Looked up on December 24, 2026, for the [marks beside names](../CLIENT_MARKS.md). No client's code or key is here, and no account was used.

| | Runs | How it knows its own players | What that needs | Built |
| --- | --- | --- | --- | --- |
| Lunar | yes | its service tells every game about the players around | nothing: our game is built on Lunar and has it in memory | yes |
| ATW | yes | [our own service](../CLIENT_MARKS.md#our-service) | a Mojang certificate of the player's | yes, not online yet |
| Dawn, until June 2026 Feather | yes, [new owner and name](https://dawn.gg/community/news/feather-is-now-dawn) | a [public address](https://dawn.gg/servers/docs/rewards-api#presence) says it for one id | nothing | yes, switched off |
| Badlion | [through Lunar's launcher](https://www.lunarclient.com/news/how-to-launch-badlion-client-on-lunar-client-step-by-step-guide) | its own signed-in service | Badlion's sign-in and its protected code | no |

## Lunar

1.8.9 gets the looks of players around with a color for the icon. Newer versions also ask for the icons of up to 80 players in the open list, at most every 3 s. Both keep a table by player id.

## Dawn

`GET https://api.dawn.gg/v2/profile/client-presence/ID` answers `{"onDawn": false, ...}`. The page calls it "public, no token" and has it for servers that show a menu of rewards. Players with a private profile always read as
no. It takes one id at a time and names no limit. Two things stand against asking it from every game without a word with them:

- Their [terms](https://dawn.gg/terms) forbid scripts that use the service "except where explicitly permitted", and the page was written for servers.
- Each question tells them the address of a player's computer and who is near.

So it is built, asks at most once in 1.5 s, and is off. Dawn's own mark in the game was not looked into: the terms forbid taking the client apart.

## Badlion

- Lunar's owner bought it in March 2025. Since August 2025 it only starts from Lunar's launcher. A wiki says it ended on March 1, 2026; Lunar's [status page](https://status.lunarclient.com/en/feed) still spoke of players
  starting it on June 29, 2026.
- Since version 3.0 it [shows its players](https://www.badlion.net/forum/thread/291938) to each other. No page or project was found that says who they are without Badlion's client.
- [OpenBadlion](https://codeberg.org/openclient/OpenBadlion), which starts the real client from other launchers, writes that everything goes over one signed-in connection it shares with the anti-cheat, and that the
  client's classes are encrypted. Asking there would mean signing in as Badlion's client and opening protected code. That was not done.
- A server sees the name `badlion`, but does not pass it on to other players. Lunar's service says `is_badlion` for friends only.

Ways that are left: ask Lunar's makers, who own both, for an address like Dawn's; or no mark. Its picture is drawn (`scripts/generate_marks.py`).
