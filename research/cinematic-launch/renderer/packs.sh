#!/bin/bash
# packs.sh old|new PACKS ARGS: the pack preview over the game files of 1.8.9 or 26.4.1
D=${ATW_TOOLCHAINS:?}; L=${SCENES_LAB:?}; export PATH="$(cygpath -u "$D")/mingw810_64/bin:$(cygpath -u "$D")/qt-6.2.1-mingw81_64/bin:$PATH"
e=$1; p=$2; shift 2; [ $e = old ] && v="1.8.9" || v="26.4.1"; [ $e = old ] && set -- --old "$@"
exec "$L/blocks/cinema.exe" --base "$L/../mc/$v/client.jar" --packs "$p" "$@"
