"""Exercise the ARM64 command contract with test doubles, without starting Wine."""
from pathlib import Path
from tempfile import TemporaryDirectory
import os
import subprocess

launcher = Path(__file__).resolve().parents[1] / 'app/src/main/assets/run.sh'
with TemporaryDirectory(prefix='kit test ') as tmp:
    root = Path(tmp)
    key = 'a' * 64
    profile = root / 'profile.txt'
    profile.write_text(f'{key}\n30\n960x540\n')
    (root / 'run.sh').write_bytes(launcher.read_bytes())
    for name, body in {
        'uname': 'echo aarch64',
        'box64': 'if [ "$1" = --version ]; then echo box64; else echo via-box; exec "$@"; fi',
        'wine64': '''test -d "$WINEPREFIX" && test -d "$XDG_CACHE_HOME" || exit 10
case "$1" in
    --version) echo wine ;;
    */sum.exe) exit 55 ;;
    *) printf '%s\\n' "$WINEPREFIX" "$DXVK_FRAME_RATE" "$@" ;;
esac'''
    }.items():
        path = root / name
        path.write_text('#!/bin/sh\n' + body + '\n')
        path.chmod(0o700)

    env = dict(HOME=tmp, PATH=tmp + os.pathsep + os.environ['PATH'])

    def launch(*args, status=0):
        result = subprocess.run(['sh', 'run.sh', *args], cwd=root, env=env,
                                text=True, stdout=subprocess.PIPE, timeout=5)
        assert result.returncode == status, result
        return result.stdout.splitlines()

    assert launch('--check') == ['box64', 'via-box', 'wine']
    assert launch('--demo') == ['via-box', 'EAX = 55']
    exe = root / 'space in name.exe'
    exe.touch()
    assert launch('--run', str(exe)) == [
        'via-box', str(root / '.local/share/shio' / key / 'prefix'),
        '30', 'explorer', '/desktop=Shio,960x540', str(exe)]
    profile.write_text('../unknown\n30\n960x540\n')
    launch('--demo', status=3)
    profile.write_text(f'{key}\n999\n960x540\n')
    launch('--demo', status=3)
