# Shio offline runtime

The APK includes separate programs and libraries. Their original licenses apply.
The Debian trixie copyright and attribution files are in system.zip under
usr/share/doc/<package>/copyright and usr/share/common-licenses. The package
versions and source locations are listed in packages.tsv. Debian sources can
also be retrieved from https://snapshot.debian.org/package/ by source and version.

* Wine 10.0, Wine project contributors, LGPL 2.1 or later.
  https://gitlab.winehq.org/wine/wine/-/tree/wine-10.0
  The Unix NT loader was modified by Shio for Android app-private files.
  Wine uses its built-in portable read path when loading PE image sections.
  The patch and license accompany the APK. For the corresponding source and rebuild,
  see https://dl.winehq.org/wine/source/10.0/wine-10.0.tar.xz and tools/runtime/loader.sh.
  WoW64 build https://github.com/Kron4ek/Wine-Builds/releases/tag/10.0
* Box64 0.3.4+dfsg-1, ptitSeb and contributors, MIT.
  https://sources.debian.org/src/box64/0.3.4%2Bdfsg-1/
* PRoot 5.1.107.105, STMicroelectronics and contributors, GPL 2 or later.
  https://github.com/termux/proot/tree/v5.1.107.105
* talloc 2.5.0, Samba contributors.
  https://www.samba.org/ftp/talloc/talloc-2.5.0.tar.gz
* libandroid-shmem 0.7, BSD 3-clause, see shmem.txt.
  https://github.com/termux/libandroid-shmem/tree/v0.7

Android packages are from https://github.com/termux/termux-packages
(packages/proot, packages/libtalloc and packages/libandroid-shmem).
Shio shortens the talloc SONAME and dependency name to libtalloc.so for APK
extraction. See tools/runtime/package.py and android.sha256 for that change,
the exact input hashes and instructions for replacing the binaries.
No Termux application, service, permission or account is required.
