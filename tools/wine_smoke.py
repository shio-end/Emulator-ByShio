"""Check rendered Direct3D 9 games and Wine Notepad over the app display protocol."""
import hashlib
import io
import json
import os
from pathlib import Path
import struct
import subprocess
import sys
import time
from PIL import Image

host = Path(__file__).resolve().parents[1] / 'app/src/main/assets/runtime/desktop.py'


def launch(exe=None, game=False, library=None, scene=False):
    def send(obj):
        raw = json.dumps(obj).encode()
        stream.write(struct.pack('>I', len(raw)) + raw)
        stream.flush()

    def frame(kind='poll', **data):
        send(dict(type=kind, **data))
        n = struct.unpack('>i', stream.read(4))[0]
        if n < 0:
            raise RuntimeError(stream.read(-n))
        if n and scene:
            data = stream.read(n)
            sky, flat, mesh = struct.unpack_from('<III', data)
            assert 0 < sky <= flat <= 30000 and 0 < mesh <= 16000
            assert sky % 3 == flat % 3 == mesh % 3 == 0
            assert n == 12 + flat * 20 + mesh * 16
            return data
        if n:
            img = Image.open(io.BytesIO(stream.read(n))).convert('RGB')
            assert img.size == ((800, 480) if library else (960, 540))
            return img

    env = os.environ.copy()
    if scene:
        env['SHIO_RELAY_GL'] = '1'
    process = subprocess.Popen([sys.executable, '-u', str(host)], stdin=subprocess.PIPE,
                               stdout=subprocess.PIPE, bufsize=0, env=env)
    with io.BufferedRWPair(process.stdout, process.stdin) as stream:
        if library:
            send(dict(app='library', id='a' * 64, path=library))
        elif exe:
            content = exe.read_bytes()
            send(dict(app='file', game=game, demo=game, length=len(content), sha256=hashlib.sha256(content).hexdigest()))
            stream.write(content)
            stream.flush()
        else:
            send(dict(app='notepad'))
        if game:
            def wait_game(status):
                until = time.monotonic() + 150
                last = None
                while time.monotonic() < until:
                    last = frame() or last
                    win = subprocess.run(['xdotool', 'search', '--onlyvisible', '--name', status],
                                         capture_output=True)
                    if win.returncode == 0 and last is not None:
                        return last
                    time.sleep(.2)
                raise RuntimeError('Missing D3D9 game state ' + status)

            initial = wait_game('GLES - Ready' if scene else 'D3D9 - Ready')
            time.sleep(.5)
            initial = frame() or initial
            label = 'library32' if library else 'relay'
            if not scene:
                initial.save(label + '-ready.png')
            def press(key):
                frame('pad', keys=[key])
                time.sleep(.15)
                frame('pad', keys=[])
            press('space')
            press('Right')
            play = wait_game('Running - lane 3')
            press('space')
            time.sleep(.25)
            play = frame() or play
            if scene:
                assert initial != play
                assert struct.unpack_from('<III', initial)[1] > struct.unpack_from('<III', play)[1]
                print('PASS: Relay scene buffers and input', flush=True)
            else:
                play.save(label + '-running.png')
                assert initial.tobytes() != play.tobytes()
                # Verify a rendered scene with the pink barrier rails and cyan ship details.
                pixels = list(play.resize((240,135)).getdata())
                assert sum(r > 160 and g < 130 and b > 80 for r,g,b in pixels) > 10
                assert sum(r < 150 and g > 160 and b > 160 for r,g,b in pixels) > 10
            press('Return')
            wait_game('Paused - lane 3')
            print('PASS:', 'GLES stream' if scene else 'Direct3D 9 scene', 'start, right, pulse, pause', label, flush=True)
        else:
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
            frame('text', text='Shio 0.6 Windows')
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
    if '--library32' in sys.argv:
        launch(game=True, library='Night Relay/Relay32.exe')
        sys.exit(0)
    relay = host.parent.parent / 'Relay.exe'
    if '--scene' in sys.argv:
        launch(relay, game=True, scene=True)
        sys.exit(0)
    launch(relay, game=True)
    if '--game' in sys.argv:
        sys.exit(0)
    launch()
    if len(sys.argv) == 2:
        launch(Path(sys.argv[1]))
