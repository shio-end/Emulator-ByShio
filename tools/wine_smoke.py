"""Exercise the on-device display protocol with real Wine Notepad and X11."""
import hashlib
import hmac
import io
import json
import os
from pathlib import Path
import secrets
import socket
import struct
import subprocess
import sys
import time
from PIL import Image

host = Path(__file__).resolve().parents[1] / 'app/src/main/assets/runtime/desktop.py'


def launch(exe=None):
    def send(obj):
        raw = json.dumps(obj).encode()
        stream.write(struct.pack('>I', len(raw)) + raw)
        stream.flush()

    def frame(kind='poll', **data):
        send(dict(type=kind, **data))
        n = struct.unpack('>i', stream.read(4))[0]
        if n < 0:
            raise RuntimeError(stream.read(-n))
        if n:
            img = Image.open(io.BytesIO(stream.read(n))).convert('RGB')
            assert img.size == (960, 540)
            return img

    key = secrets.token_bytes(32)
    with socket.socket() as server:
        server.bind(('127.0.0.1', 0))
        server.listen()
        server.settimeout(30)
        process = subprocess.Popen([sys.executable, str(host)], stdin=subprocess.PIPE)
        process.stdin.write(f'{server.getsockname()[1]}:{key.hex()}\n'.encode())
        process.stdin.close()
        conn, _ = server.accept()
    with conn, conn.makefile('rwb') as stream:
        conn.settimeout(35)
        nonce = secrets.token_bytes(32)
        stream.write(nonce)
        stream.flush()
        assert stream.read(32) == hmac.digest(key, b'host' + nonce, 'sha256')
        stream.write(hmac.digest(key, b'app' + nonce, 'sha256'))
        if exe:
            content = exe.read_bytes()
            send(dict(app='file', length=len(content), sha256=hashlib.sha256(content).hexdigest()))
            stream.write(content)
            stream.flush()
        else:
            send(dict(app='notepad'))
        until = time.monotonic() + 180
        while time.monotonic() < until:
            img = frame()
            windows = subprocess.run(['xdotool', 'search', '--onlyvisible', '--name', 'Notepad'],
                                     capture_output=True, text=True)
            if windows.returncode == 0:
                break
            time.sleep(.4)
        else:
            raise RuntimeError('No Notepad window')
        print('Notepad window', windows.stdout.strip(), flush=True)
        subprocess.run(['xdotool', 'windowfocus', windows.stdout.split()[0]], check=True)
        time.sleep(.8)
        frame()
        frame('text', text='Shio 0.4 Windows')
        time.sleep(.7)
        frame('key', key='Return')
        time.sleep(.3)
        image = frame('text', text='Wine Notepad')
        time.sleep(.5)
        image = frame() or image
        assert image is not None
        image.save('notepad-file.png' if exe else 'notepad.png')
        send(dict(type='stop'))
    assert process.wait(timeout=15) == 0


if __name__ == '__main__':
    launch()
    if len(sys.argv) == 2:
        launch(Path(sys.argv[1]))
