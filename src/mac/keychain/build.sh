#!/bin/bash
# Makes atw-keychain beside this file, on a Mac. ONLY when there is no other way: a new file is a new program for the Keychain, and every player on the Mac
# signs in once more. ATW's own build and packages take the finished file as it is (docs/SIGN_IN.md).
set -e; cd "$(dirname "$0")"
clang -arch arm64 -mmacosx-version-min=14.4 -Os -Wall -Werror -o atw-keychain atw-keychain.c -framework Security -framework CoreFoundation
strip atw-keychain
codesign --force --sign - --identifier local.atw.keychain atw-keychain
shasum -a 256 atw-keychain
