"""Shio single-session Wine host. Runs inside the on-device Debian userland."""
from pathlib import Path
import zlib
import ctypes as ct
import time
import hashlib
import io
import json
import os
import platform
import mmap
import signal
import re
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
    stream.write(struct.pack('>i', -len(data) if error else len(data)))
    if data:
        stream.write(data)
    stream.flush()


def load_guest(stream, directory):
    request = message(stream)
    if request == {'app': 'notepad'}:
        return 'notepad.exe', 'notepad', False, False, None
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
        # Only the app-private game copy is mounted. Never replace an existing game DLL.
        dll = exe.parent / 'd3d9.dll'
        if dll.is_symlink() and re.fullmatch(r'/tmp/shio-[a-z0-9_]+/shio8-d3d9.dll', os.readlink(dll)):
            dll.unlink()  # interrupted prior session
        bridge = None
        if request.get('gpu') is True:
            if any(f.name.lower() == 'd3d9.dll' for f in exe.parent.iterdir()):
                raise ValueError('Game already contains a D3D9 library')
            size = number(stream)
            if not 1024 <= size <= 131072:
                raise ValueError('Adapter length')
            bridge = read_exact(stream, size)
        return str(exe), ident, True, False, bridge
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
    return str(guest), digest.hexdigest(), bool(request.get('game')), bool(request.get('demo')), None


class XImage(ct.Structure):
    # Public Xlib XImage prefix, up to the RGB masks.
    _fields_ = [(n, ct.c_int) for n in ('width', 'height', 'xoffset', 'format')] + [
        ('data', ct.c_void_p)] + [(n, ct.c_int) for n in (
            'order', 'unit', 'bit_order', 'pad', 'depth', 'stride', 'bpp')] + [
        (n, ct.c_ulong) for n in ('red', 'green', 'blue')]


class RelayScene:
    """Single-producer buffer for the bundled Windows binary only."""
    def __init__(self, directory):
        with (directory / 'relay.map').open('x+b') as f:
            f.truncate(20 + 30000 * 20 + 16000 * 16)
            self.shared = mmap.mmap(f.fileno(), 0)

    def send(self, stream, delay):
        block = self.shared
        struct.pack_into('<I', block, 4, delay)
        if not block[0]:
            respond(stream)
            return
        sky, flat, mesh = struct.unpack_from('<III', block, 8)
        if not (0 < sky <= flat <= 30000 and 0 < mesh <= 16000 and
                sky % 3 == flat % 3 == mesh % 3 == 0):
            raise ValueError('Scene size')
        end = 20 + flat * 20 + mesh * 16
        respond(stream, memoryview(block)[8:end])
        block[0] = 0

    def close(self):
        self.shared.close()


class D3DFrames:
    """Per-launch adapter for a user-selected game. No registry/prefix edits."""
    def __init__(self, directory, exe, library, env):
        self.adapter = directory / 'shio8-d3d9.dll'
        self.adapter.write_bytes(library)
        self.alias = exe.parent / 'd3d9.dll'
        surface = directory / 'draw.map'
        with surface.open('x+b') as file:
            file.truncate(16 + 1048576)
            self.shared = mmap.mmap(file.fileno(), 0)
        env['SHIO_D3D9_MAP'] = 'Z:' + str(surface).replace('/', chr(92))
        env['WINEDLLOVERRIDES'] += ';d3d9=n'
        self.alias.symlink_to(self.adapter)
        self.deadline = time.monotonic() + 150

    def send(self, stream, delay):
        state, size = struct.unpack_from('<II', self.shared)
        if state == 0:
            if self.deadline and time.monotonic() > self.deadline:
                raise TimeoutError('No D3D9 frames')
            respond(stream)
            return
        if state != 1 or not 16 <= size <= 1048576:
            raise ValueError('Unsupported D3D9 command')
        if self.deadline:
            print('Shio imported D3D9 frame', file=sys.stderr, flush=True)
            self.deadline = None
        respond(stream, memoryview(self.shared)[16:16+size])
        self.shared[0] = 0

    def close(self):
        if self.alias.is_symlink() and os.readlink(self.alias) == str(self.adapter):
            self.alias.unlink()
        self.shared.close()


class GameFrames:
    """Read the Xvfb BGRX surface directly, without RGB repacking or a second display."""
    def __init__(self, pad):
        self.x, self.display = x, display = pad.x, pad.display
        x.XDefaultRootWindow.restype = ct.c_ulong
        x.XGetImage.restype = ct.POINTER(XImage)
        self.root = ct.c_ulong(x.XDefaultRootWindow(display))
        self.w = x.XDisplayWidth(display, 0)
        self.h = x.XDisplayHeight(display, 0)
        if (self.w, self.h) not in ((640, 360), (800, 480), (960, 540)):
            raise ValueError('Display size')
        self.jpeg = j = ct.CDLL('libturbojpeg.so.0')
        j.tjInitCompress.restype = ct.c_void_p
        j.tjBufSize.restype = ct.c_ulong
        self.capacity = j.tjBufSize(self.w, self.h, 2)  # TJSAMP_420
        self.buffer = ct.create_string_buffer(self.capacity)
        self.encoder = ct.c_void_p(j.tjInitCompress())
        if not self.encoder:
            raise RuntimeError('JPEG init')
        self.last = None

    def send(self, stream, delay):
        image = self.x.XGetImage(self.display, self.root, 0, 0, self.w, self.h, ct.c_ulong(-1), 2)
        if not image:
            raise RuntimeError('XGetImage')
        try:
            frame = image.contents
            if (frame.width, frame.height, frame.depth, frame.bpp, frame.order, frame.stride,
                    frame.red, frame.green, frame.blue) != (
                    self.w, self.h, 24, 32, 0, self.w * 4, 0xff0000, 0xff00, 0xff):
                raise ValueError('Xvfb pixel format')
            pixels = (ct.c_ubyte * (self.h * frame.stride)).from_address(frame.data)
            digest = zlib.crc32(pixels)
            if digest == self.last:
                respond(stream)
                return
            dest = ct.c_void_p(ct.addressof(self.buffer))
            size = ct.c_ulong(self.capacity)
            # TJPF_BGRX, TJSAMP_420, TJFLAG_NOREALLOC. No pointer survives XDestroyImage.
            if self.jpeg.tjCompress2(self.encoder, pixels, self.w, frame.stride, self.h, 3,
                                     ct.byref(dest), ct.byref(size), 2, 70 if delay >= 66 else 85, 1024):
                raise RuntimeError('JPEG encoding')
            self.last = digest
        finally:
            self.x.XDestroyImage(image)
        respond(stream, memoryview(self.buffer)[:size.value])

    def close(self):
        self.jpeg.tjDestroy(self.encoder)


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
        program, ident, game, demo, bridge = load_guest(stream, Path(tmp))
        root = Path.home() / '.local/share/shio4' / ident
        root.mkdir(parents=True, exist_ok=True)
        # X11 stays inside Xvfb. No external X listener or remote desktop port.
        wine = os.environ.get('SHIO_WINE', '/opt/wine-10.0-amd64-wow64/bin/wine64')
        box = ['box64'] if platform.machine() in ('aarch64', 'arm64') else []
        env = dict(os.environ, WINEPREFIX=str(root / 'prefix'), WINEDEBUG='-all',
                   WINEDLLOVERRIDES='mscoree,mshtml=', BOX64_NOBANNER='1',
                   BOX64_LD_LIBRARY_PATH='/usr/x86_64-linux-gnu/lib',
                   LIBGL_ALWAYS_SOFTWARE='1')
        gl = demo and game and env.get('SHIO_RELAY_GL') == '1'
        if not gl:
            env.pop('SHIO_RELAY_GL', None)
        if game:
            env.update(GALLIUM_DRIVER='llvmpipe', LP_NUM_THREADS='2', MESA_SHADER_CACHE_DISABLE='true')
        if os.getenv('SHIO_TRACE') == '1':
            env['WINEDEBUG'] = 'err+all,warn+module'
        scene = RelayScene(Path(tmp)) if gl else None
        if bridge:
            scene = D3DFrames(Path(tmp), Path(program), bridge, env)
        try:
            proc = subprocess.Popen([*box, wine, program], cwd=str(Path(program).parent) if program.startswith("/") else tmp, env=env, start_new_session=True,
                                stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL)
        except BaseException:
            if scene:
                scene.close()
            raise
        pad = None
        frames = scene
        try:
            pad = Pad() if game else None
            if game:
                frames = scene or GameFrames(pad)
            else:
                from PIL import ImageGrab
            last = None
            checking = ident == "notepad" or demo
            check_at = 0
            previous_title = None
            delay = 50 if env.get("SHIO_ECO") else 33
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
                    title = '^Night Relay - ' + ('GLES' if gl else 'D3D9') if demo else 'Notepad'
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
                if game and command['type'] == 'poll' and command.get('delay') in (33, 50, 66, 100):
                    delay = int(command['delay'])
                if pad and command['type'] == 'pad':
                    pad.set_keys(command['keys'])
                else:
                    event(command)
                if frames:
                    if checking:
                        respond(stream)
                    else:
                        frames.send(stream, delay)
                    continue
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
            if frames:
                frames.close()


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
