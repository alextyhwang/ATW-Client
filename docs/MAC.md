# ATW Client for the Mac

One folder with everything in it, like the packages for Windows and Linux: Minecraft 1.8.9 is inside, the other 31 versions are downloaded when you pick them.
Nothing has to be installed and no administrator password is asked for.

It runs on Macs with Apple Silicon (M1 and newer) and macOS 14.4 or newer.

## Using it

1. Put the folder where you want to keep it, for example into your home folder. Everything has to stay together in it.
2. Double-click **ATW Client** in the folder. The ATW window with LAUNCH opens.
3. Sign in at the top right. 1.8.9 starts right away; another version is downloaded first when you press LAUNCH.

You can keep ATW Client in the Dock (right-click its icon, Options, Keep in Dock). Do not drag the program alone into Applications: it looks for the rest beside itself.

`atw-launch.app` is what ATW Client starts by itself. In a terminal `atw-launch.app/Contents/MacOS/atw-launch --game-version 1.21.11` starts that version, and
`--offline` starts without an account.

A copy that came over the internet is not signed by Apple's program for developers, so macOS stops it the first time: open System Settings,
Privacy & Security, scroll down and click "Open Anyway". A copy made on the same Mac opens without that.

## Your sign-in

`config/account.dat` is encrypted with your master password, as on Windows. "Remember on this Mac" keeps that password in `config/unlock.dat`, sealed with a key in
your login Keychain ("ATW Client" in Keychain Access). A copy of the folder alone opens nothing. Only the program that made the key can read it, so after an update of ATW
you type the master password once more. The Skin page of the launcher's window asks for it as well, once each time the window was opened.

## Where things are

Everything ATW writes stays in its folder, apart from the key above and what macOS itself keeps for programs in `~/Library`.
The folders are the ones of the Windows package: `data/games/<version>` has the worlds, options, packs and mods of a version, and 1.8.9 has its own in
`data/home/AppData/Roaming/.minecraft/lunarclient`.
