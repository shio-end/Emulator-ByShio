"""Shio single-session Wine host. Runs inside the on-device Debian userland."""
from pathlib import Path
from PIL import ImageGrab
import hashlib
import io
import json
import os
import platform
import signal
import struct
import subprocess
import sys
import tempfile


def read_exact(stream, n):
    data = stream.read(n)
    if len(data) != n:
        raise EOFError()
    return data


def number(stream):
    return struct.unpack('>I', read_exact(stream, 4))[0]


def message(stream):
    size = number(stream)
    if not 1 <= size <= 8192:
        raise ValueError('Invalid request')
    return json.loads(read_exact(stream, size))


def respond(stream, data=b'', error=False):
    stream.write(struct.pack('>i', -len(data) if error else len(data)) + data)
    stream.flush()


def load_guest(stream, directory):
    request = message(stream)
    if request == {'app': 'notepad'}:
        return 'notepad.exe', 'notepad'
    if request.get('app') != 'file':
        raise ValueError('Unsupported launch')
    count = request['length']
    if not isinstance(count, int) or not 64 <= count <= 128 * 1024 * 1024:
        raise ValueError('EXE size')
    guest = directory / 'selected.exe'
    digest = hashlib.sha256()
    with guest.open('xb') as f:
        while count:
            block = read_exact(stream, min(count, 65536))
            f.write(block)
            digest.update(block)
            count -= len(block)
    with guest.open('rb') as f:
        if f.read(2) != b'MZ' or digest.hexdigest() != request['sha256']:
            raise ValueError('EXE mismatch')
    return str(guest), digest.hexdigest()


def event(command):
    kind = command['type']
    if kind == 'poll':
        return
    if kind in ('tap', 'double', 'right'):
        x = max(0, min(959, int(command['x'])))
        y = max(0, min(539, int(command['y'])))
        args = ['mousemove', str(x), str(y), 'click', '--repeat',
                '2' if kind == 'double' else '1', '3' if kind == 'right' else '1']
    elif kind == 'text':
        text = command['text']
        if len(text) > 512 or '\x00' in text:
            raise ValueError('Input length')
        args = ['type', '--delay', '3', '--', text]
    elif kind == 'key' and command['key'] in ('Return', 'Escape', 'BackSpace', 'Tab',
                                               'Up', 'Down', 'Left', 'Right', 'ctrl+s', 'ctrl+a'):
        args = ['key', command['key']]
    else:
        raise ValueError('Unknown input')
    subprocess.run(['xdotool', *args], check=True, timeout=8, stdin=subprocess.DEVNULL)


def run(stream):
    with tempfile.TemporaryDirectory(prefix='shio-') as tmp:
        program, ident = load_guest(stream, Path(tmp))
        root = Path.home() / '.local/share/shio4' / ident
        root.mkdir(parents=True, exist_ok=True)
        # X11 stays inside Xvfb. No external X listener or remote desktop port.
        wine = os.environ.get('SHIO_WINE', '/opt/wine-10.0-amd64-wow64/bin/wine64')
        box = ['box64'] if platform.machine() in ('aarch64', 'arm64') else []
        env = dict(os.environ, WINEPREFIX=str(root / 'prefix'), WINEDEBUG='-all',
                   WINEDLLOVERRIDES='mscoree,mshtml=', BOX64_NOBANNER='1',
                   BOX64_LD_LIBRARY_PATH='/usr/x86_64-linux-gnu/lib',
                   LIBGL_ALWAYS_SOFTWARE='1')
        if os.getenv('SHIO_TRACE') == '1':
            env['WINEDEBUG'] = 'err+all,warn+module'
        proc = subprocess.Popen([*box, wine, program], cwd=tmp, env=env, start_new_session=True,
                                stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL)
        try:
            last = None
            checking = ident == "notepad"
            while True:
                command = message(stream)
                if command['type'] == 'stop':
                    return
                if proc.poll() is not None:
                    respond(stream, f'Wine exit {proc.returncode}'.encode(), True)
                    return
                if checking:
                    win = subprocess.run(['xdotool', 'search', '--onlyvisible', '--name', 'Notepad'],
                                         capture_output=True, timeout=5)
                    if win.returncode == 0:
                        subprocess.run(['xdotool', 'windowfocus', win.stdout.split()[0]], timeout=5)
                        print('Shio window ready', file=sys.stderr, flush=True)
                        checking = False
                event(command)
                image = ImageGrab.grab(xdisplay=os.environ['DISPLAY'])
                digest = hashlib.blake2s(image.tobytes()).digest()
                data = b''
                if digest != last and (last is not None or image.getbbox() is not None):
                    frame = io.BytesIO()
                    image.save(frame, format='PNG', compress_level=2)
                    data = frame.getvalue()
                    last = digest
                respond(stream, data)
        finally:
            if proc.poll() is None:
                try:
                    os.killpg(proc.pid, signal.SIGTERM)
                    proc.wait(timeout=3)
                except subprocess.TimeoutExpired:
                    os.killpg(proc.pid, signal.SIGKILL)
                    proc.wait()
                except ProcessLookupError:
                    pass


if __name__ == '__main__':
    # Only the parent app has the other ends of these private pipes.
    with io.BufferedRWPair(sys.stdin.buffer.raw, sys.stdout.buffer) as stream:
        try:
            run(stream)
        except (EOFError, ConnectionError, BrokenPipeError):
            pass
        except Exception as exc:
            respond(stream, ('Runtime: ' + type(exc).__name__).encode(), True)
            raise
