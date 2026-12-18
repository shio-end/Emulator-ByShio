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
python3 - <<'PY'
from pathlib import Path
from zipfile import ZipFile, ZipInfo
folder = Path('tools/d3d9')
with ZipFile(folder/'SunCatcher.zip', 'w') as archive:
    archive.writestr(ZipInfo('SunCatcher.exe'), (folder/'SunCatcher-x86_64.exe').read_bytes())
PY
