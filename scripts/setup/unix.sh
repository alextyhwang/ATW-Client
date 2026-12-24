#!/bin/bash
# ATW Client for Mac and Linux. Run the same line again to get the newest version; settings, accounts and worlds stay.
# scripts/versions/small.py fills in the address and the hashes.
main() {
    set -eu
    base='@BASE@'
    stop() { echo "ATW Client was not installed: $1" >&2; exit 1; }
    case "$(uname -s)-$(uname -m)" in
    Darwin-arm64) system=mac app='@MAC-APP@' first='@MAC-FIRST@' folder="$HOME/Applications/ATW Client" ;;
    Darwin-*) # a Terminal under Rosetta says x86_64 on Apple Silicon too
        [ "$(sysctl -n hw.optional.arm64 2>/dev/null)" = 1 ] || stop 'it needs a Mac with Apple Silicon (M1 or newer).'
        system=mac app='@MAC-APP@' first='@MAC-FIRST@' folder="$HOME/Applications/ATW Client" ;;
    Linux-x86_64) system=linux app='@LINUX-APP@' first='@LINUX-FIRST@' folder="${XDG_DATA_HOME:-$HOME/.local/share}/atw-client" ;;
    *) stop 'it runs on Windows, on Macs with Apple Silicon and on 64-bit Linux.' ;;
    esac
    [ -n "$app" ] || stop 'there is no download for this system yet.'
    folder="${ATW_FOLDER:-$folder}"
    if pgrep -f "^$folder/" >/dev/null 2>&1; then stop 'it is open. Close it and run this line again.'; fi
    work="$(mktemp -d)"
    trap 'rm -rf "$work"' EXIT
    get() {
        curl -fsSL --retry 3 -o "$work/$1.tar.gz" "$base/$system-$1.tar.gz" || stop 'the download did not arrive. Check your internet connection.'
        if command -v sha256sum >/dev/null; then sum="$(sha256sum "$work/$1.tar.gz")"; else sum="$(shasum -a 256 "$work/$1.tar.gz")"; fi
        [ "${sum%% *}" = "$2" ] || stop 'the download arrived damaged. Try again.'
    }
    echo 'Downloading ATW Client...'
    new=; [ -f "$folder/config/settings.json" ] || new=1
    get app "$app"
    [ -z "$new" ] || get first "$first"
    echo 'Setting it up...'
    mkdir -p "$folder"
    tar -xzf "$work/app.tar.gz" -C "$folder"
    [ -z "$new" ] || tar -xzf "$work/first.tar.gz" -C "$folder"
    [ -z "${ATW_QUIET:-}" ] || { echo 'Done.'; return; }
    if [ "$system" = mac ]; then
        open "$folder/atw-config.app"
        echo "Done. ATW Client is in $folder."
    else
        program="$folder/atw-config"
        entries="${XDG_DATA_HOME:-$HOME/.local/share}/applications"
        mkdir -p "$entries"
        printf '[Desktop Entry]\nType=Application\nName=ATW Client\nExec="%s"\nIcon=%s\nCategories=Game;\nTerminal=false\n' "$program" "$folder/branding/atw-client.png" > "$entries/atw-client.desktop"
        (cd "$folder" && nohup "$program" >/dev/null 2>&1 &)
        echo 'Done. ATW Client is in your list of programs.'
    fi
}
main
