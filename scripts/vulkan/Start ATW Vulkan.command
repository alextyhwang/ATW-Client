#!/bin/sh
set -eu
cd "$(dirname "$0")"
cat NOTICE.txt
java_home="$(/usr/libexec/java_home -v 17 -a arm64)"
cd vulkan
mkdir -p home tmp
export HOME="$PWD/home" TMPDIR="$PWD/tmp"
unset JAVA_TOOL_OPTIONS JDK_JAVA_OPTIONS _JAVA_OPTIONS
exec "$java_home/bin/java" "-Duser.home=$HOME" "-Djava.io.tmpdir=$TMPDIR" \
    "-Dfabric.gameJarPath=$PWD/minecraft-1.8.9.jar" @launch.args --username ATWPlayer
