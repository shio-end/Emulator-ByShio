#!/bin/sh
set -eu
cd "$(dirname "$0")/../.."
for arch in x86_64 i686; do
    "${arch}-w64-mingw32-gcc-posix" -Os -std=c11 -Wall -Wextra -Wno-unused-parameter -Werror -s -shared \
        -Wl,--no-insert-timestamp,--kill-at tools/d3d9/bridge.c -ldxguid -luuid \
        -o "app/src/main/assets/runtime/shio9-$arch.dll"
done
for arch in x86_64 i686; do
    "${arch}-w64-mingw32-gcc-posix" -Os -std=c11 -Wall -Wextra -Werror -s -mwindows \
        -Wl,--no-insert-timestamp tools/d3d9/SunCatcher.c -ld3d9 -lgdi32 -lm \
        -o "tools/d3d9/SunCatcher-$arch.exe"
done
