# ATW Client for Windows

One folder with everything in it. Nothing has to be installed and no administrator password is asked for. Minecraft versions that are not here yet are downloaded when you pick them.

It runs on Windows 10 and 11 with 64 bit, with a graphics driver that has Vulkan. A current driver from NVIDIA, AMD or Intel has it.

## Using it

If you installed ATW Client with one line in PowerShell, it is on your desktop and in the Start menu. A new version shows up
as a button "Update" at the top of its window. The same line again also brings the newest version. Both keep everything of yours.

If you have the ZIP:

1. Right-click it, choose **Extract All**, and extract it into a folder of your own, such as Desktop, Documents or Downloads. Not Program Files.
2. Open the folder and double-click **Start ATW.cmd**. If Windows shows "Windows protected your PC", choose **More info**, then **Run anyway**. That is no administrator prompt, and it
   comes only once.

The first start shows you around, and every step can be skipped: your color, your things from Minecraft, Lunar and Badlion, the versions you want to play, the sign-in, your skin, and resource
packs. **Bring everything over** only copies; nothing changes in the other folders. **Choose** leaves single things out, or brings your worlds too. In the Game tab
**Import from Minecraft or Lunar** does it again later.

Then press **LAUNCH**. `atw-config.exe` opens the ATW window, and `"Start ATW.cmd" --offline` goes straight to the game without an account.

Windows Firewall may ask about Java. ATW works when you cancel that.

## Your sign-in

You sign in with the Microsoft account that owns Minecraft, in your browser. There is no password to invent. Windows seals the sign-in in `config/account.dat` for your Windows account on this PC: a
copy of the folder on another PC, or for another Windows user, cannot open it. After about 90 days without playing, Microsoft wants you to sign in again.

If you share your Windows account, or want one sign-in for several computers, switch on **Master Password** in the Game tab. `config/account.dat` then opens with that password anywhere, on the Mac
and Linux too. Copy it into the other package, and its first start asks for the password instead of Microsoft. **Remember on this PC** keeps the password in `config/unlock.dat`, sealed by Windows for
you alone. Forgot it? Sign in again; your settings stay.

**On a shared PC** click your name at the top right and remove every account before you leave, then delete the folder and the ZIP. Until you do that,
`data/home/.lunarclient/settings/game/accounts.json` has a Minecraft token that works for about a day.

## Where things are

Everything ATW writes stays in its folder, apart from what Windows and the graphics driver keep for every program.

| | |
| --- | --- |
| Settings of the launcher | `config/settings.json` |
| Worlds, options and packs of 1.8.9 | `data/home/AppData/Roaming/.minecraft/lunarclient` |
| Worlds, options, packs and mods of the other versions | `data/games/<version>` |
| Logs of the launcher | `logs/launcher` |

## When something doesn't work

- **The game doesn't start.** Update your graphics driver. `logs/launcher/renderer.log` names the graphics card the game used.
- **A file is missing.** Extract the ZIP again, or run the line again.
- **A server doesn't let you in.** Open PowerShell in the ATW folder, run `.\atw-launch.exe --online-readiness > readiness.txt` and open `readiness.txt`. `READY` at the end means your account is
  fine. Lines with "403" only concern cosmetics. The report never shows a password or token. It cannot look into a sign-in with a Master Password.

The ZIP has three more helpers. Run them in PowerShell in the ATW folder, with ATW closed:

| | |
| --- | --- |
| `powershell -ExecutionPolicy Bypass -File .\verify_portable_bundle.ps1` | Checks that the package is whole |
| `powershell -ExecutionPolicy Bypass -File .\diagnose_server_reachability.ps1 -Servers mc.hypixel.net` | Asks a server for its status, without an account. `status_ok` means your network reaches it; a reset or timeout is the network's, not ATW's |
| `powershell -ExecutionPolicy Bypass -File .\compact_portable_runtime.ps1` | Lets Windows store the large files packed, which saves about 190 MB. `-Undo` takes it back |
