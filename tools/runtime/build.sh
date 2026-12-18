#!/usr/bin/env bash
set -euo pipefail
arch=$(dpkg --print-architecture)
name="shio-build-$$"
mkdir -p app/build/standalone/assets/runtime frames
docker run --init -d --name "$name" -v "$PWD:/src:ro" -v "$PWD/frames:/frames" -w /frames debian:trixie-slim sleep 1200
trap 'docker container rm -f "$name" >/dev/null' EXIT
docker exec "$name" timeout 420 bash /src/tools/runtime/install.sh
docker cp app/build/loader/ntdll.so "$name:/opt/wine-10.0-amd64-wow64/lib/wine/x86_64-unix/ntdll.so"
docker exec "$name" chmod 755 /opt/wine-10.0-amd64-wow64/lib/wine/x86_64-unix/ntdll.so
cp app/build/loader/wine-* app/build/standalone/assets/runtime/
docker exec "$name" dpkg-query -W -f='${Package}\t${source:Package}\t${source:Version}\n' |
  python3 -c 'import sys,urllib.parse
for row in sys.stdin:
    p,s,v=row.strip().split("\t")
    print(p,s,v,"https://snapshot.debian.org/package/"+s+"/"+urllib.parse.quote(v,safe="")+"/",sep="\t")' > app/build/standalone/assets/runtime/packages.tsv
docker export "$name" | python3 tools/runtime/package.py "$arch"
docker exec "$name" timeout -k 10 320 xvfb-run -a -s "-screen 0 960x540x24 -noreset -nolisten tcp -extension MIT-SHM" \
  python3 -u /src/tools/wine_smoke.py /opt/wine-10.0-amd64-wow64/lib/wine/x86_64-windows/notepad.exe

# Exercise the imported game path separately from the bundled x64 game.
if [ "$arch" = arm64 ]; then
    docker exec "$name" mkdir -p '/game/Night Relay'
    docker cp tools/game/Relay32.exe "$name:/game/Night Relay/Relay32.exe"
    docker exec "$name" timeout -k 10 190 xvfb-run -a -s "-screen 0 640x360x24 -noreset -nolisten tcp -extension MIT-SHM" \
      python3 -u /src/tools/wine_smoke.py --scene
    docker exec -e SHIO_TRACE=1 -e SHIO_ECO=1 "$name" timeout -k 10 190 xvfb-run -a -s "-screen 0 800x480x24 -noreset -nolisten tcp -extension MIT-SHM" \
      python3 -u /src/tools/wine_smoke.py --library32
fi

# Use the ordinary EXE library entry point, with no game-specific scene protocol.
archgame=x86_64
if [ "$arch" = arm64 ]; then archgame=i686; fi
docker exec "$name" mkdir -p /game
docker cp "tools/d3d9/SunCatcher-$archgame.exe" "$name:/game/"
docker exec "$name" timeout -k 10 170 xvfb-run -a -s "-screen 0 800x480x24 -noreset -nolisten tcp -extension MIT-SHM" \
    python3 -u /src/tools/d3d9/check.py "$archgame"
