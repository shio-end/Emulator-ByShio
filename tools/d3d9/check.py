"""Exercise the imported Direct3D API via a standalone Win32 game in /game."""
import hashlib
import json
from pathlib import Path
import struct
import subprocess
import sys
import time

assets = Path(__file__).resolve().parents[2] / 'app/src/main/assets/runtime'
arch = sys.argv[1]
exe = Path('/game') / ('SunCatcher-' + arch + '.exe')
original = hashlib.sha256(exe.read_bytes()).digest()
proc = subprocess.Popen([sys.executable, '-u', str(assets/'desktop.py')],
                        stdin=subprocess.PIPE, stdout=subprocess.PIPE)


def send(raw):
    proc.stdin.write(struct.pack('>I', len(raw)) + raw)
    proc.stdin.flush()


def message(**fields):
    send(json.dumps(fields).encode())


uploads = draws = 0

def frame(keys=None):
    global uploads, draws
    message(**({'type':'poll'} if keys is None else {'type':'pad','keys':keys}))
    n, = struct.unpack('>i', proc.stdout.read(4))
    data = proc.stdout.read(abs(n))
    if n < 0:
        raise RuntimeError(data)
    if n:
        tag, width, height = struct.unpack_from('<III',data)
        assert tag == 0x39474853 and (width,height) == (800,480)
        assert struct.unpack_from('<I',data,16)[0] == 1
        offset = 20
        kinds = []
        while offset < n:
            count, flags, primitive, reserved = struct.unpack_from('<4I',data,offset)
            assert primitive == 4 and count % 3 == 0
            kinds.append(flags & 449)
            offset += 80
            if flags & 64:
                draws += 1
                assert count == 6 and reserved & ~32 == 769
                if reserved & 32:
                    uploads += 1
                    assert draws == 1 and struct.unpack_from('<II',data,offset) == (128,128)
                    offset += 8
                    assert data[offset:offset+4] == bytes.fromhex('171334ff')
                    assert data[offset+4*(20*128+4):offset+4*(20*128+5)] == bytes.fromhex('ff419dff')
                    offset += 128*128*4
                assert uploads == 1
            else:
                assert reserved == 0
            if flags & 256:
                vertices, = struct.unpack_from('<I',data,offset)
                assert vertices == count//6*4 and vertices > 0
                if flags & 64:
                    assert vertices == 4 and struct.unpack_from('<f',data,offset+16)[0] == 0
                offset += 4 + vertices*20
                indices = struct.unpack_from('<%dH' % count,data,offset)
                assert indices[:6] == (0,1,2,0,2,3) and max(indices) == vertices-1
                offset += count*2
            else:
                assert count == 264
                offset += count*16
        assert offset == n and kinds == [257,448,0,257]
    return data


def wait(state):
    end = time.monotonic() + 130
    while time.monotonic() < end:
        raw = frame()
        if raw and subprocess.run(['xdotool','search','--onlyvisible','--name','Sun Catcher - '+state],
                                  capture_output=True).returncode == 0:
            return raw
        time.sleep(.12)
    raise TimeoutError(state)


try:
    message(app='library',id='a'*64,path=exe.name,gpu=True)
    send((assets/('shio9-' + arch + '.dll')).read_bytes())
    initial = wait('0 - lane 2')
    for key in ('space','Right'):
        frame([key])
        time.sleep(.18)
        frame([])
    assert initial != wait('1 - lane 3')
    frame(['Return'])
    time.sleep(.2)
    frame([])
    wait('2 - lane 3')
    assert uploads == 1 and draws >= 3
    print('PASS: static and dynamic vertex buffers, shared quad indices, one texture upload across',draws,'frames')
    message(type='stop')
    assert proc.wait(timeout=15) == 0
    assert not (exe.parent/'d3d9.dll').is_symlink()
    assert hashlib.sha256(exe.read_bytes()).digest() == original
    print('PASS: imported Sun Catcher',arch,'D3D9 geometry, start, move, pause, cleanup')
finally:
    if proc.poll() is None:
        proc.terminate()
