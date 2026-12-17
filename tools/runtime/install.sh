#!/bin/bash
# Executed only at build time in a disposable Debian container.
set -eu
arch=$(dpkg --print-architecture)
case "$arch" in arm64|amd64) ;; *) exit 1;; esac
export DEBIAN_FRONTEND=noninteractive
apt-get update
apt-get install -y --no-install-recommends ca-certificates curl xz-utils python3 python3-pil libturbojpeg0 \
  xvfb xauth xdotool fonts-dejavu-core fonts-thai-tlwg libgl1 libgl1-mesa-dri libglx-mesa0 libxtst6 libxinerama1 \
  libxcursor1 libxrandr2 libxrender1 libxi6 libxxf86vm1 libxcomposite1 libxext6 libxfixes3 \
  libfreetype6 libfontconfig1 libasound2t64 libgnutls30t64 libudev1 libvulkan1
if [ "$arch" = arm64 ]; then
  apt-get install -y --no-install-recommends libgcc-s1-amd64-cross libstdc++6-amd64-cross
fi
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
cd "$work"
if [ "$arch" = arm64 ]; then
curl -fsSL --retry 3 https://deb.debian.org/debian/pool/main/b/box64/box64_0.3.4+dfsg-1_arm64.deb -o box.deb
echo '1ab649e3642e8bb1e3041b3fd29627f303ffc9375d71bfd5c05444c103ece1f1  box.deb' | sha256sum -c -
dpkg-deb -x box.deb box
install -m 755 box/usr/bin/box64 /usr/local/bin/box64
install -m 644 box/etc/box64.box64rc /etc/box64.box64rc
mkdir -p /usr/share/doc/box64
cp -a box/usr/share/doc/box64/. /usr/share/doc/box64/
fi
curl -fsSL --retry 3 https://github.com/Kron4ek/Wine-Builds/releases/download/10.0/wine-10.0-amd64-wow64.tar.xz -o wine.txz
echo 'aeebbbf239e548f0136f1cd72a2e109dd9a572a8f703da3c09fa40d74d5c255f  wine.txz' | sha256sum -c -
mkdir -p /opt
tar -xJf wine.txz -C /opt
if [ "$arch" = arm64 ]; then
box64 --version
BOX64_LD_LIBRARY_PATH=/usr/x86_64-linux-gnu/lib box64 /opt/wine-10.0-amd64-wow64/bin/wine64 --version
else
/opt/wine-10.0-amd64-wow64/bin/wine64 --version
fi
echo SHIO_RUNTIME_INSTALLED
