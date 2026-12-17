"""Shio single-session Wine host. Runs inside the on-device Debian userland."""
from pathlib import Path
from PIL import ImageGrab
import ctypes as ct
import time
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
        return 'notepad.exe', 'notepad', False, False
    if request.get('app') == 'library':
        path = Path(request['path'])
        ident = request['id']
        if (path.is_absolute() or '..' in path.parts or path.suffix.lower() != '.exe' or
                len(ident) != 64 or any(c not in '0123456789abcdef' for c in ident)):
            raise ValueError('Game path')
        base = Path('/game')
        exe = (base / path).resolve(strict=True)
        if not exe.is_relative_to(base) or not exe.is_file():
            raise ValueError('Missing game')
        return str(exe), ident, True, False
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
    return str(guest), digest.hexdigest(), bool(request.get('game')), bool(request.get('demo'))


class Pad:
    """One X connection for all held buttons, including simultaneous movement and actions."""
    def __init__(self):
        x = self.x = ct.CDLL('libX11.so.6')
        self.test = ct.CDLL('libXtst.so.6')
        x.XOpenDisplay.restype = ct.c_void_p
        self.display = ct.c_void_p(x.XOpenDisplay(None))
        if not self.display.value:
            raise RuntimeError('No X display')
        self.held = set()
        self.codes = {}
        for name in ('Left', 'Right', 'Up', 'Down', 'space', 'Return', 'Escape',
                     'w', 'a', 's', 'd', 'e', 'z', 'x', 'Shift_L', 'Control_L'):
            symbol = x.XStringToKeysym(name.encode('ascii'))
            self.codes[name] = x.XKeysymToKeycode(self.display, ct.c_ulong(symbol))

    def set_keys(self, keys):
        wanted = set(keys)
        if not wanted.issubset(self.codes):
            raise ValueError('Unknown key')
        for group, pressed in ((self.held - wanted, 0), (wanted - self.held, 1)):
            for key in sorted(group):
                self.test.XTestFakeKeyEvent(self.display, self.codes[key], pressed, ct.c_ulong(0))
        self.x.XFlush(self.display)
        self.held = wanted

    def close(self):
        self.set_keys([])
        self.x.XCloseDisplay(self.display)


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
        program, ident, game, demo = load_guest(stream, Path(tmp))
        root = Path.home() / '.local/share/shio4' / ident
        root.mkdir(parents=True, exist_ok=True)
        # X11 stays inside Xvfb. No external X listener or remote desktop port.
        wine = os.environ.get('SHIO_WINE', '/opt/wine-10.0-amd64-wow64/bin/wine64')
        box = ['box64'] if platform.machine() in ('aarch64', 'arm64') else []
        env = dict(os.environ, WINEPREFIX=str(root / 'prefix'), WINEDEBUG='-all',
                   WINEDLLOVERRIDES='mscoree,mshtml=', BOX64_NOBANNER='1',
                   BOX64_LD_LIBRARY_PATH='/usr/x86_64-linux-gnu/lib',
                   LIBGL_ALWAYS_SOFTWARE='1')
        if game:
            env.update(GALLIUM_DRIVER='llvmpipe', LP_NUM_THREADS='2', MESA_SHADER_CACHE_DISABLE='true')
        if os.getenv('SHIO_TRACE') == '1':
            env['WINEDEBUG'] = 'err+all,warn+module'
        proc = subprocess.Popen([*box, wine, program], cwd=str(Path(program).parent) if program.startswith("/") else tmp, env=env, start_new_session=True,
                                stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL)
        pad = None
        try:
            pad = Pad() if game else None
            last = None
            checking = ident == "notepad" or demo
            check_at = 0
            previous_title = None
            while True:
                command = message(stream)
                if command['type'] == 'stop':
                    return
                if proc.poll() is not None:
                    respond(stream, f'Wine exit {proc.returncode}'.encode(), True)
                    return
                trace_demo = demo and os.getenv('SHIO_TRACE') == '1'
                if (checking or trace_demo) and time.monotonic() >= check_at:
                    check_at = time.monotonic() + .7
                    title = '^Night Relay - D3D9' if demo else 'Notepad'
                    win = subprocess.run(['xdotool', 'search', '--onlyvisible', '--name', title],
                                         capture_output=True, timeout=5)
                    if win.returncode == 0 and win.stdout.strip():
                        wid = win.stdout.split()[0]
                        if checking:
                            subprocess.run(['xdotool', 'windowfocus', wid], timeout=5)
                            print('Shio window ready', file=sys.stderr, flush=True)
                            checking = False
                        if trace_demo:
                            current = subprocess.run(['xdotool', 'getwindowname', wid], timeout=5,
                                                     capture_output=True).stdout.strip()
                            if previous_title != current:
                                print(current[:96], file=sys.stderr, flush=True)
                                previous_title = current
                if pad and command['type'] == 'pad':
                    pad.set_keys(command['keys'])
                else:
                    event(command)
                image = ImageGrab.grab(xdisplay=os.environ['DISPLAY'])
                digest = hash(image.tobytes()) if game else hashlib.blake2s(image.tobytes()).digest()
                data = b''
                if digest != last and (last is not None or image.getbbox() is not None):
                    frame = io.BytesIO()
                    if game:
                        image.save(frame, format='JPEG', quality=85)
                    else:
                        image.save(frame, format='PNG', compress_level=2)
                    data = frame.getvalue()
                    last = digest
                respond(stream, data)
        finally:
            if pad:
                pad.close()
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
