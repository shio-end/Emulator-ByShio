"""Black-box smoke test for an English Android emulator with the debug APK installed."""
from pathlib import Path
import re
import subprocess
import time
import xml.etree.ElementTree as ET


def adb(*args):
    return subprocess.check_output(['adb', *map(str, args)], timeout=60)


def screen():
    adb('shell', 'uiautomator', 'dump', '/sdcard/shio-test.xml')
    tree = ET.fromstring(adb('exec-out', 'cat', '/sdcard/shio-test.xml'))
    return [n for n in tree.iter('node') if n.get('package') == 'dev.shio.emulator.smoke']


def find(text):
    for _ in range(5):
        nodes = screen()
        for node in nodes:
            if ' '.join(node.get('text', '').split()) == ' '.join(text.split()):
                return node
        time.sleep(1)
    raise AssertionError((text, [n.get('text') for n in nodes]))


def tap(text):
    left, top, right, bottom = map(int, re.findall(r'\d+', find(text).get('bounds')))
    adb('shell', 'input', 'tap', (left + right) // 2, (top + bottom) // 2)
    time.sleep(0.6)


def capture(name):
    Path('screens').mkdir(exist_ok=True)
    Path('screens', name + '.png').write_bytes(adb('exec-out', 'screencap', '-p'))


def home():
    adb('shell', 'am', 'start', '-W', '-S', '-n', 'dev.shio.emulator.smoke/dev.shio.emulator.MainActivity')
    time.sleep(2)


home()
try:
    find('Calc.exe  ·  Integer calculator')
    capture('home')
    tap('Calc.exe  ·  Integer calculator')
    tap('×')
    find('36')
    capture('calculator')
    tap('Close')
    tap('Notes.exe  ·  Text editor')
    find('Shio Notes')
    field = next(n for n in screen() if n.get('class') == 'android.widget.EditText')
    x, y, _, _ = map(int, re.findall(r'\d+', field.get('bounds')))
    adb('shell', 'input', 'tap', x + 30, y + 30)
    time.sleep(1)
    adb('shell', 'input', 'text', 'HelloShio')
    if b'mInputShown=true' in adb('shell', 'dumpsys', 'input_method'):
        adb('shell', 'input', 'keyevent', 'BACK')
    tap('Count')
    find('9')
    capture('notes')
    home()
    tap('Open Wine Notepad')
    find('Keyboard')
    for attempt in range(90):
        time.sleep(2)
        logs = adb('logcat', '-d', 'ShioRuntime:D', '*:S')
        if b'Launch failed' in logs:
            raise RuntimeError('Wine startup error')
        if b'Shio window ready' in logs:
            break
    else:
        raise RuntimeError('Wine Notepad did not appear')
    time.sleep(2)
    capture('notepad')
    tap('Keyboard')
    def tap_node(node):
        a, b, c, d = map(int, re.findall(r'\d+', node.get('bounds')))
        adb('shell', 'input', 'tap', (a + c) // 2, (b + d) // 2)
        time.sleep(.5)
    tap_node(next(n for n in screen() if n.get('class') == 'android.widget.EditText'))
    adb('shell', 'input', 'text', 'ShioOffline')
    find('ShioOffline')
    if b'mInputShown=true' in adb('shell', 'dumpsys', 'input_method'):
        adb('shell', 'input', 'keyevent', 'BACK')
    tap_node(next(n for n in screen() if n.get('resource-id') == 'android:id/button1'))
    time.sleep(2)
    capture('notepad-text')
    print('PASS: offline Wine Notepad running in the Android app')
    print('PASS: Calc.exe 12 x 3 = 36, Notes.exe HelloShio = 9')
except Exception:
    capture('failure')
    print(adb('logcat', '-d', 'AndroidRuntime:E', 'ShioRuntime:D', '*:S').decode(errors='replace')[-24000:])
    raise
