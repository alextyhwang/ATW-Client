# Movement and sounds

How things move in the launcher, how LAUNCH turns into the game and the game closes, the scene of an update, and the interface sounds. How things look at rest is in
[UI_DESIGN.md](UI_DESIGN.md).

## Rules

The setup and the launcher's widgets move with `Motion` (`src/gui/style/motion.*`): one number on its way to another, on one clock that runs only while something moves.

- `kQuick` (120 ms) for an answer to the hand, `kShort` (180) for a change of state, `kPage` (240) for another page, never more than `kLong` (280). Eased, no bouncing.
- `to()` starts from where the number is now, so a second click turns a movement around. Nothing waits for a movement, and no click is lost to one.
- With the system's switch for less motion (`Motion::reduced()`) everything is there at once.
- A frame that comes late makes a movement later and takes nothing out of it, because downloads keep the processor busy.
- Only pictures move. `Passage` lays one of how an area was and one of how it is over the real thing, which already works; clicks go through. In a frame there is no layout, no
  `setFixedHeight` and no repaint of the window for something small. What lies on a card lies on a `CardSurface`, which is opaque.
- At rest nothing is painted.
- Scenes take `LaunchShow::easeOut`, `cubic-bezier(.23,1,.32,1)`, for things that arrive or leave, and `cubic-bezier(.77,0,.175,1)` for things that move or grow.

### While something loads

What comes later than its page has its empty shape there, in its place and size, with a slow band of light over it: `Skeleton` (`src/gui/widgets/skeleton.*`) in the launcher, `Skeleton.java` in the game.

- A page has one `Skeleton` and tells it whenever something may have changed whether anything is still missing (`expect`). The shapes come after 150 ms, stay at least 350, and go away in `kShort` over what took their
  place. While it `holds()`, the page shows shapes although all is here.
- `Skeleton::paint` draws a piece and its part of the light. The light is one for the whole window and goes on from tile to tile. It is the one movement longer than `kLong`.
- **No timer to stop**: painting a piece is what keeps the light going, so it ends by itself when no shape is painted, also in a hidden window. With less motion the shapes stand still.
- There are as many shapes as things the last time (`last`, `remember`: `data/cache/shapes.json`), otherwise as many as fit.
- Loading that failed is not missing any more: `expect(false)`, and the page says what is wrong. Where somebody has to sign in first there are no shapes.
- What is known already is never a shape: the account's name, the names of the packs in use.
- `setup_test skeleton OUT` plays all of it with a made-up engine that answers late, and saves rows of pictures.

### Measuring

`setup_motion` measures the real window without a screen. Build with `-DATW_TESTS=ON`, put Qt's `bin` in `PATH`, set `QT_QPA_PLATFORM=offscreen` and, for a screen at 200 %,
`QT_SCALE_FACTOR=2`. Run it alone; it is not in ctest because it measures.

    setup_motion-package/setup_motion 1920x1040 12            # all; the slowest hundredth has to stay below 4 ms of processor time
    ATW_BUSY=8 setup_motion-package/setup_motion 1920x1040 6  # while eight threads work as an install does: are frames late?
    setup_motion-package/setup_motion 608x785 2 "+page" OUT   # one of them, with what paints how long, and its frames

## Launch animation

`LaunchShow` (`src/launch/launchshow.*`) turns the launcher into the game on Windows, Linux and the Mac. It is an opaque window over the screen: the launcher's rows fade, the window grows,
the letters of LAUNCH break into squares and become the title, and the button becomes the loading bar. `atw-config` plays it itself. A start from the desktop runs it as
`atw-launch --show`, because `atw-launch` is busy starting Java.

- Minecraft loads in a small window and fills the screen only when its menu opens, so the animation stays until then. The game (`Show`, `Loading`, `Reveal`) draws the same
  picture underneath and goes on with it as the main menu.
- **Title, bar and background squares use the same formulas in C++ and Java. Change both.** `MenuSkinTest` compares the order of the squares, the letters and the wordmark. The words
  are as large as the main menu's small ones (`Type.loading`).
- Both sides talk through small files in `data/tmp/launch-show`, listed in `launchshow.h`. How long the last start of a version took is kept there for the bar's pace.
- The window appears once, at its final place, and always answers: a thread beside it (`Desk`) reads files and the Mac's list of windows, and nothing waits for the pictures.
- It gives way to a game window of another size only after that size has stayed for 0.7 s. macOS lets every window grow into its place; ours and the game's do not
  (`MacDesktop::ordinary`, `openGamesStill`).
- **It is an ordinary window, and nothing of ours comes to the front by itself.** Whoever goes to another program in the middle of a start stays there; the game loads on behind.
  - On the Mac the loading window is at the level of all others: in Mission Control, in Cmd+Tab and in the Dock. The launcher keeps the keyboard until the menu is ready, so the game's window opens under it. Only if the game's
    window comes to lie over it does it go directly above that one (`keepOrder`), wherever that is.
  - Java, Qt and macOS itself like to put a new program in front. `src/mac/front.mm` is loaded into every game as a Java agent, before Java's own window code: the game may only come forward while one of our
    programs is there, and has no icon in the Dock before the launcher gives it the keyboard, so there is one icon and not two while it loads. It must have it by then: macOS gives the menu bar only to a program with an
    icon, and when the launcher hides with the menu bar still its own, a third program comes to the front. `atw-launch` never comes forward beside the launcher, only when the player opened it by its own icon. A question it has to ask while the player is
    somewhere else jumps in the Dock instead.
  - A game that starts in full screen waits with that until its own window has the keyboard, so also until the player is back (`WindowMode.start`, 1.8.9 on the Mac). While the launcher
    still had it, the window filled the screen but the game went on drawing the size from before. The loading window stays over the other programs until that is done.
  - **A game is above other programs only while it is in use**, on every version. GLFW, SDL and Java put a full-screen window over everything, the menu bar too, and SDL (since 26.3) leaves it there when the player
    goes to another program. `front.mm` watches `setLevel:` and takes the window down when the player leaves and up when they are back (`scripts/tests/front_test.mm`, with a window nobody can see).
  - When a game ended and macOS gave the front to whichever program was next, the launcher may take it: the player did not go there (`MacDesktop::inFront`). After Quit it comes at once.
  - Windows keeps it on top only while the loading window or the game is in front.
- Full screen is read from Lunar's `optionsLC.txt`, which wins over `options.txt`.
- A sign-in or password window comes first: `AccountGate::asking` ends the animation, and it plays after the answer.
- Esc or the end of the game end it, and so do 150 seconds on 1.8.9 and 10 minutes on newer versions, which may prepare their mods for minutes.
- With less motion, movement becomes fades. `ATW_LAUNCH_SHOW=0` in the environment starts the game without it.

### The words of a start

`src/launch/startlines.cpp` has all of them. What studies say about waiting, and what is only opinion: [research/waiting.md](research/waiting.md).

| Start | Above the bar | Below it |
| --- | --- | --- |
| Usual, 3 to 12 s | one line about ATW, the same to the end | 1.8.9: Space for Hypixel |
| Longer | another line after 12 s, unless the menu comes within 6 | the same |
| Much slower than the last starts (1.8 times and 15 s), or 25 s without any to compare with | that it is slow and still loading | lines about ATW, where Hypixel is not offered |
| First of a newer version that is not prepared | that it can take minutes | lines about ATW from the start |
| Mods or files changed | that the next one is quick again | the same after 4 s |
| Speed mods are downloaded, or the sign-in has no answer for 4 s | the megabytes, or who is waited for | the same |

- **Our own steps are never shown.** `doing` and the words in `at` are only for `StartGuess`.
- The loading line stays at the track's left edge and the percentage at its right edge, so changing from 9% to 10% never moves either side. A dark fade rises from the track behind both and keeps them readable where the flight is bright. It comes in with the track, and launcher and game draw the same one, or it would jump when the game takes over.
- A line is true for this version and for what the player has set: `Need` names the switch or key it depends on, and it is left out when that was changed. It is one sentence of at most 45 letters
  that somebody understands who never played. No basics of Minecraft, nothing many servers forbid, no jokes.
- A line comes again only after all others were there. One that was not on the screen for 2.5 s counts as not seen, so the next start has it again (`lines` in `data/tmp/launch-show`).
- Nothing takes a line's place before it stood for 2.5 s, and it fades. From the moment the menu is ready nothing changes.
- The launcher writes what stands above its bar into `line`, and the game's loading screen draws that (`Show.line`), so nothing changes between the two. Without the launcher's window, and when packs load later,
  the game says "Loading".
- `startwords_test` checks length, order, versions and that the mods still have those keys; `startwords_test list` prints all lines. `show_test` plays starts: `words`, `reasons`, `slow`, `bar`.

**The bar goes by time.** What is left of it goes over what is left of the wait (`toGo`: `StartGuess`, and the camera's landing), a little slower first and faster at the end. So it never goes back, never rests at a step
and is full when the menu can be seen. The game's own count leaps: with it the bar stood still for up to two seconds on the way, and for two more at 100 %.

### The flight

On Windows and the Mac, a version with a film in `branding/film` has a camera flight through rooms instead of the squares, which comes to rest on the main menu's picture (`src/launch/film.*`).
Linux keeps the squares: its package has no decoder for H.265, and what a system brings differs with the graphics card and the distribution.

- A film can begin at several places (`starts` in its `.json`, each with a picture). `FilmPlan::begin` takes the one that leaves as much of the film as the game needed the last time, so a computer that is ready
  after 8 seconds sees a short flight and not the first third of a long one. The launcher shows that picture (`Scenes::Kind::Cover`), never the end. It moves from the moment it fills the window, and the letters land over
  it: it never stands still.
- **It flies between .6 and 1.5 times the film's own speed** and changes that gently, from the first second to the landing: no creeping and no rush. `FilmPace` decides the speed and, in the gap after each room, whether the
  next room or the ending follows. All gaps look the same, so nobody sees the change. When the menu is there about two seconds of film are left, and the menu waits for them; the camera comes to rest on the film's last
  picture. Nothing fades from one view to another. Only a menu that comes more than twice as late as thought gets a glide at .25, slower still in its last
  seconds: it never stands still, however long the game takes.
- **`StartGuess` says when the menu comes.** It keeps the times of the last five starts (`start-VERSION` in `data/tmp/launch-show`) and of the steps on the way: Java, the window, what the game loads. Each step of this start
  that comes sooner or later corrects the guess, so a slow start is known early. The first start of a new build counts apart. A very first one is compared with usual steps.
- At least 60 new pictures reach the screen every second. Rooms have 60 for a second of film and are never flown slower than that. The endings have 240 in three layers, and the reader decodes only the layers the speed
  needs (`FilmPace::detail`, `Reel::layers`).
- `pace_test table` prints speeds, new pictures and waits for menus after 8 to 38 seconds, guessed right and 30 % off both ways. In a real start `ATW_FILM_OUT` and `ATW_FILM_ALL=1` (below) save every picture with
  its place in the film.
- A menu that is there so much too soon that it would wait more than five seconds is flown to at up to twice the film's speed. What still takes over seven seconds, or a graphics card that is too slow, stops
  the film, and the menu's picture comes over it in squares.
- Every picture on the screen is blended from the two of the film around it, in whole steps of the monitor's refresh. Showing the nearest one stutters. Where it goes faster than the film, it is the mean of up to
  five that it passed, as in a real camera.
- **The last picture of the launcher and the first of the game are the same**, so the change cannot be seen: name, words and bar on the same pixels (`RoomTest`), the film's last
  picture is the menu's, also where the menu's is darker in the middle (`NIGHT` in `encode.sh`). So a film and `branding/scenes/VERSION.jpg` are made together and go into every package together. On the Mac the colors have to mean the same too: up to 26.1 the game's window takes the screen's own, since 26.2 it asks for sRGB. `LaunchShow::appear` does as the
  game does, and the film's layer as its window. Saved pictures do not show a difference there; only what macOS makes of a window does (`CGWindowListCreateImage`, which a program may ask about its own).
- In full screen on the Mac (off by default) the last seconds stutter: 5 to 15 pictures a second. macOS turns on its Game Mode the moment the game fills the screen, and lets other programs work only now and
  then. Without `LSSupportsGameMode` in the game's bundle it is smooth, but then the game has no Game Mode at all. Marking the launcher as a game, a real-time thread, and keeping or taking back the front do not help:
  the game takes the front itself. What is left to try is a game that fills the screen only when the camera has landed.
- While the camera still flies over the game's menu, the game draws only 12 pictures a second (`Show.frames`): in full screen on a Mac it else takes the chip for pictures nobody sees, and the film gets 10 a second.
- `filmplayer.*` reads the file, keeps the pace and changes scenes for both systems. `film_win.cpp` and `film_mac.mm` only decode and draw.
- Each place in the file has a reading thread of its own, and where the film may go on next is always read ahead, so a change of scene never waits for the disk.
- The films are H.265 with 1440 lines. Windows often has no decoder for it, but nearly every graphics card since about 2015 does: `pack.py` writes down what the card has to know about each
  picture, and Direct3D 11 hands that over. One picture is compared with its fingerprint before the film is shown. A driver that gets it wrong, or a card slower than 1.5 times the film's
  pace, gives the squares.
- The Mac plays the same files with VideoToolbox and Metal, at the real pixels of a Retina screen. VideoToolbox wants to hear about the whole stream first, which the files leave out, so `film_mac.mm`
  writes that down again from the table of the pictures. The fingerprint has to match there too. It shows about 60 pictures a second, also on a screen with 120, to keep the Mac cool. A Mac that is
  already hot or has no memory left gets the squares.
- `film_test VERSION SECONDS` ([the test build](../README.md#tests)) plays a film alone, without a game, and says how many pictures came late. In a test build of the launcher `ATW_FILM_OUT` (a folder) and
  `ATW_FILM_ALL=2` save every second picture of a real start as the player sees it. In a test build on the Mac the folder `ATW_FILM_OUT` gets a picture of every
  second and the times the screen really showed each one.
- No film, no decoder, a player's own menu picture or less motion give the squares too. `data/tmp/launch-show/film` says why.
- The menu's picture of such a version is the film's last picture. A usual start sees each room once.
- A film can have a second ending (`spawn` in its `.json`), where a player appears on the server. `Film::finale` chooses, until the film is in an ending.
- Making one: [research/cinematic-launch/scene](../research/cinematic-launch/scene/README.md). Why a film: [the research](research/cinematic-launch.md).

The picture goes when our main menu has been drawn. Another page can come first: a server chosen in the settings, a question of Minecraft's. Then `Show.other` (1.8.9: `Show.tick`) uncovers the game;
otherwise the picture would stay for minutes. Minecraft's own welcome page is left out (`Menus.instead`).

### Straight into Hypixel

In 1.8.9 one line below the bar offers to join Hypixel, and Space turns that on or off, whichever window has the keyboard. The last choice stays (`joinHypixel` in `config/theme.json`, off at
first). The line is not there when the start is offline, nobody is signed in or a server was chosen in the settings.

- `atw-launch` writes `online` when somebody is signed in, and the game takes its word for it. The launcher writes `join`. The game reads that from the moment its menu would be drawn until
  the launcher is gone, writes `joining` and connects as a click on Hypixel in the server list does (`Join.java`): once, without asking the other servers of the list and without sending a command.
- Windows and Linux tell the launcher that Space is down while the game has the keyboard. macOS tells no program about the keys in another's window, so there the game counts them for it from
  the moment it has a window (`space`; `Show.listen`, `src/mac/scroll.mm`).
- The menu is there seconds before the camera has landed, and in those seconds the line is offered as well. After such a late yes the camera still lands at the menu, and the launcher waits up to a
  second for `joining`. If the game does not answer, or on Esc, the yes is taken back.
- The game's log has one line about it (`Hypixel from the loading screen`): asked or not, whether launcher and game say that somebody is signed in, and joining or menu.
- The window stays over the connecting screens until the game writes `world` into `drawn`: the player has a place, and what is in view within 100 blocks is drawn (`Arrival.java`).
  `joined-VERSION` keeps how long that took. The film fades into the game for 400 ms, because it has shaders and the game mostly has none.
- Anything else uncovers the game at once with the screen it has: a refusal, an old sign-in, a question about a resource pack, an empty world, a game that ended, or 20 seconds. Launcher and
  game both count those. Esc while the game loads leads to the menu, this once.
- `show_test` plays all of it without a game. [scripts/tests/connect](../scripts/tests/connect/README.md) has a server for real starts, never Hypixel: `-Datw.join.test=127.0.0.1:PORT`
  replaces the address and takes only this computer. `ATW_TEST_ONLINE` stands in for the sign-in, only in a build with `-DATW_TESTS=ON`.

## The menu in motion

The main menu's picture moves where `branding/scenes` has a `.loop` beside a version's `.jpg`: the camera stands still, and light, water, clouds, plants and animals go round in about 12 seconds.
Snow, specks or sparks are drawn on top (`Air`), so they are sharp and never repeat. The loading screen, the pages and the HUD editor keep the still picture.

- `MovingPicture` reads the file, `Living` shows it, the same code for all versions. A thread of its own works out ten pictures a second, only the squares that change, and the game sends them to its
  textures a part with each frame. Every frame is a blend of two pictures, so it is as smooth as the monitor. In 1.8.9 the menu is drawn at least 60 times a second for it (`Turns`).
- It comes in over 2 seconds on top of the still picture. Its first picture is the still one as closely as the game can film it again, so only clouds and light change softly.
- A busy computer gets it slower, never in stops; one that is far too slow gets the still picture back. So do less motion, a player's own background, a missing or broken file. After 20 seconds on another
  page or in a world its memory is given back.
- What moves in the scene has to move slowly, a few pixels from one of the ten pictures to the next: in a blend of two, anything faster looks double.
- The file is our own (`MovingPicture` describes it): a JPEG and, for each picture, the squares that changed. Java can play no film, and a decoder would be a library for each system.
- Making one: `loop.py` in [research/cinematic-launch/loop](../research/cinematic-launch/loop/loop.py), from a film of the picture game with its steps `clock` and `alive loop`. Look at the light of the whole film first: one
  flicker in it comes back in every round.

## Closing

Quit, Alt+F4 and the window's X look the same from every screen: the game's last picture gets 5 percent smaller and fades in 0.3 seconds, with the launcher or the desktop behind it.
`atw-launch` draws it (`src/launch/closefade.*`) from a photo of the game's window, so nothing in the menus has to match. With less motion it only fades. Without a photo, and on a
Mac, the game closes plainly.

## Update scene

`src/gui/widgets/updatescene.*` over the whole window, and `updatesign.*`, the button at the top that leads there. What the player sees is in [UPDATES.md](UPDATES.md); this is how.

- Everything is worked out from one clock (`Motion`, in seconds) and the numbers of the work, so `advance()` can play the scene at any pace. `update_scene OUT` saves its stages,
  `update_scene OUT film` gives raw frames for ffmpeg, `update_scene OUT time` measures the painting. It is a target of [the test build](../README.md#tests), lies in `update_scene-package` and runs
  with `QT_QPA_PLATFORM=offscreen`. The moments it saves are written in `scripts/tests/setup/update_scene.cpp`: change them with the scene's timing.
- What the squares build: in our own copies the numbers of the two builds, "v9" and then "v10"; for players "ATW", because 1.0.0 before and after says nothing (`UpdateNews::oldName`, `newName`).
- The old number shrinks into the line below, "v9 >>> v10", while its squares burst into a ring. They leave it as fast as the work goes on, and never in less than a second and a half together; the percentage and the arrows
  are the share of them that left, and the ring turns faster the further it is. When all is there the ring falls into the number (`falls`), and the moment it arrives (`shock`) starts everything else: the wave
  through the squares of the ground, the beams, the burst, a shake of a few pixels.
- A launcher from before v10 does not know the numbers, so the new one shows all of that itself (`retells`).
- Letters and numbers come from `LaunchShow::lay`, colors from `LaunchShow::ink`, so they are those of the launch animation. The numbers have no counterpart in Java.
- **The old launcher's last picture and the new one's first are the same**, the logo in the middle of the same rectangle. After a change to `paintCard` a launcher of the version before still has to
  match it, or the logo jumps once.
- It scales with the window from 0.5 to 1.5 and keeps whole pixels for the squares. Under it nothing of the launcher is painted.
- With less motion there is no ring, no light and no folding: the number fills up in its place.

## Interface sounds

Buttons have Minecraft's own click, in the game and in the launcher. The launcher makes its tab, switch, slider and LAUNCH sounds from that click too, out of the installed game
(`gameClick()` and `buttons()` in `src/util/uisounds.cpp`), and takes `click.ogg` until a game is there.

`python scripts/generate_sounds.py` (NumPy, SciPy, ffmpeg with libvorbis) makes the files in `res/sounds` from nothing, without recordings. Alex found
reused Minecraft sounds not good enough for the launch and asked for calm, made ones. `LEVEL` sets their peaks; leave room, because the launcher adds its voices and limits the sum with `tanh`.

- In the launch, `grow` starts 170 ms after the press. In `letters` nine letters leave 46 ms apart and land 505 ms later. Both follow the times in `launchshow.cpp`.
- `loading` is a loop of 16 s whose last chord and room run into the first. Listen to the join after encoding.
- `playSquare` plays one note for squares that arrive, panned to where they are, from the pentatonic scale of D major.
- The game plays `ready` itself (`Sounds`, `sounds.json`). Its three contacts at 330, 385 and 440 ms belong to Singleplayer, Settings and
  the name on Multiplayer arriving in the main menu (`Reveal`, `MainMenu`); move them together.
- Both programs follow the switch Interface Sounds, `sounds` in `config/theme.json`. Off, our menus are silent.
