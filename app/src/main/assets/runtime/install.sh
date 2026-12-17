#!/bin/bash
# Executed inside the dedicated Debian userland, only on explicit installation.
set -eu
[ "$(uname -m)" = aarch64 ] || { echo 'ARM64 required' >&2; exit 1; }
export DEBIAN_FRONTEND=noninteractive
apt-get update
apt-get install -y --no-install-recommends ca-certificates curl xz-utils python3 python3-pil \
  xvfb xauth xdotool fonts-dejavu-core fonts-thai-tlwg libgl1 libgl1-mesa-dri libxinerama1 \
  libxcursor1 libxrandr2 libxrender1 libxi6 libxxf86vm1 libxcomposite1 libxext6 libxfixes3 \
  libfreetype6 libfontconfig1 libasound2t64 libgnutls30t64 libudev1 libvulkan1 \
  libgcc-s1-amd64-cross libstdc++6-amd64-cross
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
cd "$work"
curl -fsSL --retry 3 https://deb.debian.org/debian/pool/main/b/box64/box64_0.3.4+dfsg-1_arm64.deb -o box.deb
echo '1ab649e3642e8bb1e3041b3fd29627f303ffc9375d71bfd5c05444c103ece1f1  box.deb' | sha256sum -c -
dpkg-deb -x box.deb box
install -m 755 box/usr/bin/box64 /usr/local/bin/box64
install -m 644 box/etc/box64.box64rc /etc/box64.box64rc
curl -fsSL --retry 3 https://github.com/Kron4ek/Wine-Builds/releases/download/10.0/wine-10.0-amd64-wow64.tar.xz -o wine.txz
echo 'aeebbbf239e548f0136f1cd72a2e109dd9a572a8f703da3c09fa40d74d5c255f  wine.txz' | sha256sum -c -
mkdir -p /opt
tar -xJf wine.txz -C /opt
box64 --version
BOX64_LD_LIBRARY_PATH=/usr/x86_64-linux-gnu/lib box64 /opt/wine-10.0-amd64-wow64/bin/wine64 --version
echo SHIO_RUNTIME_INSTALLED
