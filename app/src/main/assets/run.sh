#!/bin/sh
# External Linux ARM64 bridge. Never launched by the Android app.
set -eu
umask 077
kit=$(CDPATH='' cd -- "$(dirname -- "$0")" && pwd)
case "$(uname -m)" in
    arm64|aarch64) box=$(command -v box64) || { echo 'Box64 is missing' >&2; exit 2; } ;;
    x86_64) box='' ;; # Test the same PE with native x86-64 Wine.
    *) echo 'Requires Linux ARM64 or x86-64' >&2; exit 2 ;;
esac
wine=${WINE64:-$(command -v wine64 || true)}
case "$wine" in /*) test -x "$wine" || exit 2 ;; *) echo 'Set WINE64 to the absolute x64 Wine loader path' >&2; exit 2 ;; esac
{
    read -r id
    read -r fps
    read -r size
} < "$kit/profile.txt"
case "$id" in ''|*[!a-f0-9]*) exit 3 ;; esac
[ "${#id}" = 64 ] || exit 3
case "$fps:$size" in 30:960x540|45:1280x720|60:1280x720) ;; *) exit 3 ;; esac
root="$HOME/.local/share/shio/$id"
export WINEPREFIX="$root/prefix" XDG_CACHE_HOME="$root/cache" DXVK_FRAME_RATE="$fps"
mkdir -p "$WINEPREFIX" "$XDG_CACHE_HOME"
wine_run() {
    if [ -n "$box" ]; then "$box" "$wine" "$@"; else "$wine" "$@"; fi
}
case "${1:-}" in
    --check) if [ -n "$box" ]; then "$box" --version; fi; wine_run --version ;;
    --demo)
        rc=0
        wine_run "$kit/sum.exe" || rc=$?
        [ "$rc" = 55 ] || { echo "Expected 55, got $rc" >&2; exit 4; }
        echo "EAX = 55" ;;
    --run)
        [ "$#" = 2 ] && [ -f "$2" ] || exit 5
        exe=$(realpath -- "$2")
        cd "$(dirname -- "$exe")"
        wine_run explorer "/desktop=Shio,$size" "$exe" ;;
    *) echo 'Usage: sh run.sh --check | --demo | --run /path/to/trusted.exe' >&2; exit 1 ;;
esac
