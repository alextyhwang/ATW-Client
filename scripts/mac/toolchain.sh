#!/bin/bash
# What the Mac build needs besides Apple's command line tools, cmake and ninja: Qt 6.12.1 as Qt gives it out, unpacked into one folder.
# Installs nothing. Older ones such as 6.8.3 need the AGL framework, which Apple's tools no longer have. Homebrew's Qt would do as well, but programs built with it only run on the macOS it was made for.
#
#   scripts/mac/toolchain.sh FOLDER          then cmake ... -DCMAKE_PREFIX_PATH=FOLDER/qt
set -euo pipefail
mkdir -p "$1/qt"; cd "$1"
QT=https://download.qt.io/online/qtsdkrepository/mac_x64/desktop/qt6_6121/qt6_6121/qt.qt6.6121.clang_64/6.12.1-0-202611180803
for module in qtbase qtsvg; do
  part=$module-MacOS-MacOS_26-Clang-MacOS-MacOS_26-X86_64-ARM64.7z
  curl -fsSL "$QT$part" -o "$part"
  echo "$(curl -fsSL "$QT$part.sha1" | cut -c1-40)  $part" | shasum -c
  tar -xf "$part" -C qt
  rm "$part"
done
echo "ready in $PWD"
