# ATW Client for the Mac

One folder with everything in it. Nothing has to be installed and no administrator password is asked for. Minecraft versions that are not here yet are downloaded when you pick them.

It runs on Macs with Apple Silicon (M1 and newer) and macOS 14.4 or newer.

## Using it

If you installed ATW Client with one line in the Terminal, it is in `Applications/ATW Client` in your home folder. A new version shows up as a button "Update" at the top of its window. The same line
again also brings the newest version. Both keep everything of yours.

If you have the folder itself:

1. Put the folder where you want to keep it, for example into your home folder. Everything has to stay together in it.
2. Double-click **ATW Client** in the folder. The ATW window with LAUNCH opens.
3. Sign in at the top right. A version that is not here yet is downloaded first when you press LAUNCH.

You can keep ATW Client in the Dock (right-click its icon, Options, Keep in Dock). Do not drag the program alone into Applications: it looks for the rest beside itself.

`atw-launch.app` is what ATW Client starts by itself. In a terminal `atw-launch.app/Contents/MacOS/atw-launch --game-version 1.21.11` starts that version, and
`--offline` starts without an account.

A copy that came over the internet is not signed by Apple's program for developers, so macOS stops it the first time: open System Settings,
Privacy & Security, scroll down and click "Open Anyway". A copy made on the same Mac opens without that.

## Your sign-in

There is no password to invent: your sign-in is in `config/account.dat`, sealed with a key in your login Keychain. A copy of the folder opens nothing on another Mac or for another user. Updates keep it.
Only the first version with this, v16, asks you to sign in with Microsoft once more.

If ATW asks for a master password you never chose, click "Sign in instead". Older versions wanted one from everybody.

If you want one sign-in for several computers, switch on "Master Password" in the Game tab: `config/account.dat` then opens with that password anywhere, on Windows and Linux
too. Copy it into the other package, and its first start asks for the password instead of Microsoft. "Remember on this Mac" keeps the password in `config/unlock.dat`, sealed
with a key in your Keychain ("ATW Client" in Keychain Access), and updates keep it. If the Keychain doesn't keep it, you type it once each time you open
the launcher. Forgot it? Sign in again; your settings stay.

## Your files

ATW doesn't look into Downloads, Desktop or Documents by itself, so macOS has nothing to ask. For a pack you downloaded click "Add" in Packs, in the launcher or the game, or drop it on the launcher's list.
If the ATW folder itself lies in one of those, macOS asks once whether ATW may use it.

## Where things are

Everything ATW writes stays in its folder, apart from the key above and what macOS itself keeps for programs in `~/Library`.
The folders are the ones of the Windows package: `data/games/<version>` has the worlds, options, packs and mods of a version, and 1.8.9 has its own in
`data/home/AppData/Roaming/.minecraft/lunarclient`.
