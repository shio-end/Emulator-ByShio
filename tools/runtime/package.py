"""Build the app-private filesystem from a clean Debian container export."""
import hashlib
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tarfile
import tempfile
from zipfile import ZipFile, ZIP_DEFLATED

ABI = {'arm64': ('arm64-v8a', 'aarch64'), 'amd64': ('x86_64','x86_64')}
arch = sys.argv[1]
abi, target = ABI[arch]
out = Path('app/build/standalone')
libs = out / 'jni' / abi
assets = out / 'assets' / 'runtime'
for d in (libs, assets):
    d.mkdir(parents=True, exist_ok=True)

# SHA-256s from the Termux Main package indexes. Never use a floating version.
with tempfile.TemporaryDirectory() as tmp:
    for line in Path('tools/runtime/android.sha256').read_text().splitlines():
        expected, path = line.split()
        if not path.endswith(f'_{target}.deb'):
            continue
        deb = Path(tmp) / Path(path).name
        if os.getenv('SHIO_DEBS'):
            shutil.copyfile(Path(os.environ['SHIO_DEBS']) / deb.name, deb)
        else:
            subprocess.run(['curl', '-fsSL', '--retry', '3', '-o', deb,
                            'https://packages.termux.dev/apt/termux-main/' + path], check=True)
        if hashlib.sha256(deb.read_bytes()).hexdigest() != expected:
            raise ValueError(path)
        subprocess.run(['dpkg-deb', '-x', deb, tmp], check=True)
    prefix = Path(tmp) / 'data/data/com.termux/files/usr'
    for src, name in [('bin/proot','proot'), ('libexec/proot/loader','loader'),
                      ('lib/libandroid-shmem.so','android-shmem'), ('lib/libtalloc.so','talloc')]:
        # Android extracts only lib*.so. Shorten the SONAME/NEEDED without changing offsets.
        data = (prefix / src).read_bytes().replace(b'libtalloc.so.2\0', b'libtalloc.so\0\0\0')
        (libs / ('lib' + name + '.so')).write_bytes(data)
    shutil.copyfile(prefix / 'share/doc/libandroid-shmem/copyright', assets / 'shmem.txt')
for license_name in ('GPL-2', 'GPL-3', 'LGPL-2.1', 'LGPL-3'):
    shutil.copyfile('/usr/share/common-licenses/' + license_name, assets / (license_name + '.txt'))
shutil.copyfile('tools/runtime/NOTICE.md', assets / 'NOTICE.md')

size = 0
links = []
modes = []
with tarfile.open(fileobj=sys.stdin.buffer, mode='r|', bufsize=1024*1024) as tar, \
     ZipFile(assets / 'system.zip', 'w', ZIP_DEFLATED, compresslevel=3) as z:
    for entry in tar:
        path = entry.name.removeprefix('./').rstrip('/')
        if not path or path.startswith(('etc/hosts','etc/hostname','etc/resolv.conf','etc/machine-id',
                                        'etc/apt/', 'usr/share/locale/', 'usr/share/man/',
                                        'usr/share/zoneinfo/', 'usr/lib/apt/', 'usr/lib/llvm',
                                        'usr/lib/python3/dist-packages/apt', 'usr/share/apt/',
                                        'usr/share/lintian/', 'usr/share/bash-completion/')):
            continue
        if path.split('/')[0] not in ('etc','usr','opt','bin','sbin','lib','lib64'):
            continue
        if '/__pycache__/' in path or path.endswith('.pyc'):
            continue
        if any(part in ('','.','..') for part in path.split('/')) or any(c in path for c in '\n\t\\'):
            raise ValueError(path)
        if entry.issym() or entry.islnk():
            target_path = entry.linkname if entry.issym() else '/' + entry.linkname.lstrip('/')
            links.append(path + '\t' + target_path)
        elif entry.isfile():
            with tar.extractfile(entry) as source, z.open(path, 'w') as dest:
                shutil.copyfileobj(source, dest)
            if entry.mode & 0o111:
                modes.append(path)
            size += entry.size
    for item in ('usr/bin/python3','usr/bin/xvfb-run','usr/bin/Xvfb','opt/wine-10.0-amd64-wow64/bin/wine64',
                 *(['usr/local/bin/box64'] if arch == 'arm64' else [])):
        if item not in z.namelist() and not any(s.startswith(item + '\t') for s in links):
            raise ValueError(item)
    z.writestr('@exec', '\n'.join(modes))
    z.writestr('@links', '\n'.join(links))
digest = hashlib.file_digest((assets / 'system.zip').open('rb'), 'sha256').hexdigest()
(assets / 'system.txt').write_text(f'{abi}\n{size}\n{digest}\n')
print(abi, size, digest)
