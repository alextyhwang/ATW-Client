# ATW Client for Linux

One folder with everything in it. Nothing has to be installed and no administrator password is asked for. Minecraft versions that are not here yet are downloaded when you pick them.

## Using it

If you installed ATW Client with one line in a terminal, it is in your list of programs and its folder is `~/.local/share/atw-client`. A new version shows up as a button "Update" at the top of its
window. The same line again also brings the newest version. Both keep everything of yours.

If you have the archive:

1. Unpack `ATW-Linux*.tar.gz` into a folder of your own, for example your home folder:
   `tar -xzf ATW-Linux*.tar.gz`. Your file manager's "Extract here" does the same.
2. Open the folder and start **Start ATW.sh**. In GNOME (Ubuntu, Fedora) right-click it and choose "Run as a Program"; KDE and most others
   ask or start it with a double click. The ATW window with LAUNCH opens.
3. After the first start ATW Client is in your desktop's menu as well. The entry goes away by itself when you delete the folder.

If your file manager only shows the text of the file, open a terminal in the folder and type `./atw-config`.

`./atw-launch` starts the version you chose last, `./atw-launch --game-version 1.21.11` another one, and `./atw-launch --offline` starts without an account.

## What it runs on

A 64-bit PC (x86_64) with a desktop, glibc 2.34 or newer, a graphics driver with OpenGL, and for 26.4 and later one with Vulkan. By that measure:

- Ubuntu 22.04 and newer, Linux Mint 21 and newer, Pop!_OS 22.04 and newer
- Debian 12 and newer
- Fedora 35 and newer, Red Hat Enterprise Linux 9 and its relatives
- openSUSE Leap 15.6 and newer, Tumbleweed
- Arch, Manjaro, EndeavourOS, SteamOS 3 (desktop mode)

The window, the secure connection and Java were tried in Ubuntu 22.04 and 24.04, Debian 12, Fedora 45, Rocky Linux 9 and openSUSE Leap 15.6, the games on an
Arch-based laptop with Intel graphics. The others follow from their versions.

Why these: Lunar's own files for Linux ask for glibc 2.34, so nothing older can run them, and the launcher is built to need no more than that.
Not on Alpine or Void with musl, NixOS without `nix-ld`, or on ARM computers.

The launcher brings its own Qt and the small X11 libraries that many distributions leave out. From the system it takes what every desktop has:
libX11, OpenGL, fontconfig, freetype, glib, D-Bus and OpenSSL 3.

## X11 and Wayland

The launcher uses X11, also on a Wayland desktop, where Xwayland gives it that. Only so can the launch animation lie over the game. If there is no X11 it uses
Wayland: then the animation fills the screen, and the game closes without fading. `QT_QPA_PLATFORM=wayland ./atw-config` asks for Wayland.
Minecraft chooses for itself. 1.8.9 always needs X11 or Xwayland.

## Your sign-in

There is no password to invent. `config/account.dat` is sealed with a key of this computer:

- in your desktop's keyring (GNOME Keyring, KWallet, KeePassXC: anything that speaks Secret Service), if there is one
- otherwise in `~/.local/share/atw-client/unlock.key`, a file only your user can read

A copy of the folder alone opens nothing. If you want one sign-in for several computers, switch on "Master Password" in the Game tab: `config/account.dat` then opens
with that password anywhere, on Windows and the Mac too. Copy it into the other package, and its first start asks for the password instead of Microsoft.
"Remember on this PC" keeps the password in `config/unlock.dat`, sealed with the same key as above. If that key can't be reached, you type the password once each time you
open the launcher. Forgot it? Sign in again; your settings stay.

## Where things are

Everything ATW writes stays in its folder, with three exceptions: the menu entry `~/.local/share/applications/atw-client.desktop` (`ATW_DESKTOP_ENTRY=0` in the
environment leaves it out), the key above, and the graphics driver's shader cache in `~/.cache`.
