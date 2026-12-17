#!/usr/bin/env bash
# Build Wine's x86-64 Unix NT loader for Android app-private storage.
set -euo pipefail
root=$PWD
assets=$root/app/build/loader
mkdir -p "$assets"
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
cd "$work"
curl -fsSL --retry 3 https://dl.winehq.org/wine/source/10.0/wine-10.0.tar.xz -o wine.tar.xz
echo 'c5e0b3f5f7efafb30e9cd4d9c624b85c583171d33549d933cd3402f341ac3601  wine.tar.xz' | sha256sum -c -
tar -xf wine.tar.xz
patch -d wine-10.0 -p1 < "$root/tools/runtime/wine-android.patch"
mkdir obj
cd obj
../wine-10.0/configure --enable-win64 --without-unwind --without-mingw --disable-tests --without-x --without-freetype > configure.log || { tail -40 configure.log; exit 1; }
make -s -j4 dlls/ntdll/ntdll.so
cd ..
install -m 755 -s obj/dlls/ntdll/ntdll.so "$assets/ntdll.so"
cp wine-10.0/COPYING.LIB "$assets/wine-license.txt"
cp "$root/tools/runtime/wine-android.patch" "$assets/"
cp wine.tar.xz "$root/app/build/wine-10.0.tar.xz"
