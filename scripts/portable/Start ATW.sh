#!/bin/sh
# Opens ATW Client from this folder. With words behind it, such as --offline, it goes straight to the game.
cd "$(dirname "$(readlink -f "$0")")" || exit 1
if [ ! -x ./atw-config ]; then
    # Some programs that unpack archives forget what was a program.
    chmod +x atw-config atw-launch tools/* runtime/java/bin/* runtime/java/lib/jexec runtime/java/lib/jspawnhelper
fi
[ $# -eq 0 ] && exec ./atw-config
exec ./atw-launch "$@"
