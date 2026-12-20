"""Linux only. Measure the Windows game stack in a private Xvfb, excluding Android.

Requires Python 3, psutil, Xvfb, xdotool, Wine and the dependencies of desktop.py.
Use an idle machine and a dedicated Wine home. Compare warm runs of both builds.
"""
import argparse
import ctypes
import hashlib
import json
import os
from pathlib import Path
import statistics
import tempfile
import shutil
import struct
import subprocess
import sys
import time

import psutil


def measure(host, exe, sun=None, gpu=False, polls=120):
    command = [sys.executable, '-u', str(host)]
    if sun:
        command = ['proot', '--kill-on-exit', '-0', '-k', '6.1.0', '--link2symlink',
                   '-b', str(sun) + ':/game', *command]
    process = subprocess.Popen(command,
                               stdin=subprocess.PIPE, stdout=subprocess.PIPE)
    bridge = psutil.Process(process.pid)
    harness = psutil.Process()

    def send(message, body=b''):
        payload = json.dumps(message).encode()
        process.stdin.write(struct.pack('>I', len(payload)) + payload + body)
        process.stdin.flush()

    def frame(**event):
        send(event or {'type': 'poll'})
        n, = struct.unpack('>i', process.stdout.read(4))
        if n < 0:
            raise RuntimeError(process.stdout.read(-n))
        return process.stdout.read(n)

    backend = 'GLES' if os.getenv('SHIO_RELAY_GL') == '1' else 'D3D9'
    if sun:
        lib = (host.parent/'shio9-x86_64.dll').read_bytes()
        send(dict(app='library', id='b'*64, path='sun.exe', gpu=gpu),
             struct.pack('>I', len(lib)) + lib if gpu else b'')
        ready, running = 'Sun Catcher - 0', 'Sun Catcher - 1'
    else:
        game = exe.read_bytes()
        send(dict(app='file', game=True, demo=True, length=len(game),
                  sha256=hashlib.sha256(game).hexdigest()), game)
        ready, running = backend + ' - Ready', backend + ' - Running'
    try:
        for _ in range(400):
            frame()
            if subprocess.run(['xdotool', 'search', '--onlyvisible', '--name', ready],
                              capture_output=True).returncode == 0:
                break
            time.sleep(.25)
        else:
            raise TimeoutError('No game')
        time.sleep(.8)
        frame(type='pad', keys=['space'])
        time.sleep(.12)
        frame(type='pad', keys=[])
        time.sleep(.3)
        # First-time shader compilation can delay the first input on WineD3D.
        for _ in range(100):
            if subprocess.run(['xdotool', 'search', '--name', running],
                              stdout=subprocess.DEVNULL).returncode == 0:
                break
            frame()
            time.sleep(.1)
        else:
            raise TimeoutError(running)
        if sun:
            bridge = next(child for child in bridge.children(recursive=True)
                          if child.name().startswith('python') and str(host) in child.cmdline())
        latency, sizes, rss, pss = [], [], [], []
        cpu = bridge.cpu_times()
        began = time.monotonic()
        restarts = 0
        for i in range(polls):
            start = time.monotonic()
            data = frame()
            if data:
                latency.append((time.monotonic() - start) * 1000)
                sizes.append(len(data))
            rss.append(bridge.memory_info().rss / 1048576)
            if i % 20 == 10:
                total = 0
                names = set()
                for child in harness.children(recursive=True):
                    try:
                        if child.status() != psutil.STATUS_ZOMBIE:
                            names.add(child.name())
                            total += child.memory_full_info().pss
                    except psutil.NoSuchProcess:
                        pass
                required = {'services.exe', 'sun.exe' if sun else 'selected.exe', 'explorer.exe', 'wineserver', 'Xvfb'}
                if not required.issubset(names):
                    raise RuntimeError(f'Incomplete Wine process tree {names}. Wait for prior runs to exit.')
                pss.append(total / 1048576)
                if sun and polls > 120 and subprocess.run(
                        ['xdotool', 'search', '--onlyvisible', '--name', 'Sun Catcher - [34]'],
                        stdout=subprocess.DEVNULL).returncode == 0:
                    frame(type='pad', keys=['space'])
                    time.sleep(.12)
                    frame(type='pad', keys=[])
                    restarts += 1
            time.sleep(max(0, .04 - (time.monotonic() - start)))
        end = bridge.cpu_times()
        result = dict(changed=len(latency), latency_ms=statistics.median(latency),
                      bridge_rss_mib=statistics.median(rss), stack_pss_mib=statistics.median(pss),
                      cpu_ms_per_poll=1000*(end.user+end.system-cpu.user-cpu.system)/polls,
                      mean_bytes=statistics.mean(sizes))
        if polls > 120:
            result.update(polls=polls, seconds=time.monotonic()-began, restarts=restarts,
                          pss_mib=dict(first=pss[0], last=pss[-1], peak=max(pss), samples=len(pss)))
        print(json.dumps(result), flush=True)
    finally:
        if process.poll() is None:
            send(dict(type='stop'))
        process.wait(timeout=15)


if __name__ == '__main__':
    assets = Path(__file__).resolve().parents[1] / 'app/src/main/assets'
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--host', type=Path, default=assets/'runtime/desktop.py')
    parser.add_argument('--exe', type=Path, help='Trusted build of Relay, or Sun Catcher with --sun')
    parser.add_argument('--size', choices=['640x360', '800x480', '960x540'], default='640x360')
    parser.add_argument('--sun', choices=['wine', 'gl'], help='Imported Sun Catcher, requires proot')
    parser.add_argument('--polls', type=int, default=120,
                        help='Number of frame requests. Above 120, restart completed Sun Catcher rounds.')
    args = parser.parse_args()
    if args.polls < 120:
        parser.error('--polls must be at least 120')
    # PR_SET_CHILD_SUBREAPER keeps daemonized Wine services in the measured tree.
    if ctypes.CDLL(None).prctl(36, 1, 0, 0, 0):
        raise OSError('subreaper unavailable')
    with subprocess.Popen(['Xvfb', '-displayfd', '1', '-noreset', '-screen', '0', args.size+'x24',
                           '-nolisten', 'tcp', '-extension', 'MIT-SHM'], stdout=subprocess.PIPE) as display:
        try:
            os.environ['DISPLAY'] = ':' + str(int(display.stdout.readline()))
            if args.sun:
                with tempfile.TemporaryDirectory(prefix='sun-') as tmp:
                    shutil.copyfile(args.exe or Path(__file__).parent/'d3d9/SunCatcher-x86_64.exe', Path(tmp)/'sun.exe')
                    measure(args.host, args.exe, tmp, args.sun == 'gl', args.polls)
            else:
                measure(args.host, args.exe or assets/'Relay.exe', polls=args.polls)
        finally:
            display.terminate()
