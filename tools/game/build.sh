#!/bin/sh
set -eu
cd "$(dirname "$0")/../.."
build_relay() {
    "$1" -std=c11 -Os -ffp-contract=off -Wall -Wextra -Werror -s -mwindows -Wl,--no-insert-timestamp \
        tools/game/relay.c -o "$2" -ld3d9 -lgdi32 -lm
}
build_relay "${CC:-x86_64-w64-mingw32-gcc}" app/src/main/assets/Relay.exe
if [ "${1:-}" = "--both" ]; then
    build_relay "${CC32:-i686-w64-mingw32-gcc}" tools/game/Relay32.exe
fi
