#!/bin/sh
set -eu
cd "$(dirname "$0")/../.."
compiler=${CC:-x86_64-w64-mingw32-gcc}
"$compiler" -std=c11 -Os -ffp-contract=off -Wall -Wextra -Werror -s -mwindows -Wl,--no-insert-timestamp \
    tools/game/relay.c -o app/src/main/assets/Relay.exe -ld3d9 -lgdi32 -lm
