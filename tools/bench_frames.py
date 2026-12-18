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
import struct
import subprocess
import sys
import time

import psutil


def measure(host, exe):
    process = subprocess.Popen([sys.executable, '-u', str(host)],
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
    game = exe.read_bytes()
    send(dict(app='file', game=True, demo=True, length=len(game),
              sha256=hashlib.sha256(game).hexdigest()), game)
    try:
        for _ in range(400):
            frame()
            if subprocess.run(['xdotool', 'search', '--onlyvisible', '--name', backend + ' - Ready'],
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
        subprocess.run(['xdotool', 'search', '--name', backend + ' - Running'],
                       stdout=subprocess.DEVNULL, check=True)
        latency, sizes, rss, pss = [], [], [], []
        cpu = bridge.cpu_times()
        for i in range(120):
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
                required = {'services.exe', 'selected.exe', 'explorer.exe', 'wineserver', 'Xvfb'}
                if not required.issubset(names):
                    raise RuntimeError(f'Incomplete Wine process tree {names}. Wait for prior runs to exit.')
                pss.append(total / 1048576)
            time.sleep(max(0, .04 - (time.monotonic() - start)))
        end = bridge.cpu_times()
        print(json.dumps(dict(changed=len(latency), latency_ms=statistics.median(latency),
                              bridge_rss_mib=statistics.median(rss), stack_pss_mib=statistics.median(pss),
                              cpu_ms_per_poll=1000*(end.user+end.system-cpu.user-cpu.system)/120,
                              mean_bytes=statistics.mean(sizes))), flush=True)
    finally:
        if process.poll() is None:
            send(dict(type='stop'))
        process.wait(timeout=15)


if __name__ == '__main__':
    assets = Path(__file__).resolve().parents[1] / 'app/src/main/assets'
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--host', type=Path, default=assets/'runtime/desktop.py')
    parser.add_argument('--exe', type=Path, default=assets/'Relay.exe')
    parser.add_argument('--size', choices=['640x360', '800x480', '960x540'], default='640x360')
    args = parser.parse_args()
    # PR_SET_CHILD_SUBREAPER keeps daemonized Wine services in the measured tree.
    if ctypes.CDLL(None).prctl(36, 1, 0, 0, 0):
        raise OSError('subreaper unavailable')
    with subprocess.Popen(['Xvfb', '-displayfd', '1', '-noreset', '-screen', '0', args.size+'x24',
                           '-nolisten', 'tcp', '-extension', 'MIT-SHM'], stdout=subprocess.PIPE) as display:
        try:
            os.environ['DISPLAY'] = ':' + str(int(display.stdout.readline()))
            measure(args.host, args.exe)
        finally:
            display.terminate()
