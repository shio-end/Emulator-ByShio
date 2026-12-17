#!/usr/bin/env bash
# Build Wine's x86-64 Unix NT loader for Android app-private storage.
set -euo pipefail
root=$PWD
assets=$root/app/build/standalone/assets/runtime
archive=$assets/system.zip
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
cd "$work"
curl -fsSL --retry 3 https://dl.winehq.org/wine/source/10.0/wine-10.0.tar.xz -o wine.tar.xz
echo 'c5e0b3f5f7efafb30e9cd4d9c624b85c583171d33549d933cd3402f341ac3601  wine.tar.xz' | sha256sum -c -
tar -xf wine.tar.xz
patch -d wine-10.0 -p1 < "$root/tools/runtime/wine-android.patch"
mkdir obj
cd obj
../wine-10.0/configure --enable-win64 --without-mingw --disable-tests --without-x --without-freetype > configure.log || { tail -40 configure.log; exit 1; }
make -s -j4 dlls/ntdll/ntdll.so
cd ..
dest=opt/wine-10.0-amd64-wow64/lib/wine/x86_64-unix/ntdll.so
install -D -m 755 -s obj/dlls/ntdll/ntdll.so "$dest"
zip -q "$archive" "$dest"
python3 - "$assets" "$dest" <<'PY'
import hashlib, pathlib, sys, zipfile
base = pathlib.Path(sys.argv[1])
archive = base / 'system.zip'
with zipfile.ZipFile(archive) as z:
    assert z.read(sys.argv[2]) == pathlib.Path(sys.argv[2]).read_bytes()
    total = sum(i.file_size for i in z.infolist() if not i.filename.startswith('@'))
with archive.open('rb') as src:
    digest = hashlib.file_digest(src, 'sha256').hexdigest()
meta = base / 'system.txt'
meta.write_text(f'{meta.read_text().splitlines()[0]}\n{total}\n{digest}\n')
PY
cp wine-10.0/COPYING.LIB "$assets/wine-license.txt"
cp "$root/tools/runtime/wine-android.patch" "$assets/"
