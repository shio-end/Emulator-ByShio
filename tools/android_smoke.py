"""Black-box smoke test for an English Android emulator with the debug APK installed."""
from pathlib import Path
from PIL import Image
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


def game_status(title):
    deadline = time.monotonic() + 240
    while time.monotonic() < deadline:
        logs = adb('logcat', '-d', 'ShioRuntime:D', '*:S')
        if b'Launch failed' in logs:
            raise RuntimeError('Direct3D launch failed')
        if title.encode() in logs:
            print('PASS:', title, flush=True)
            return
        time.sleep(.6)
    raise RuntimeError('No game state ' + title)


def game(gl=False):
    backend = 'GLES' if gl else 'D3D9'
    tap('Play Night Relay  ·  ' + ('OpenGL ES' if gl else 'DirectX 9'))
    find('SPACE')
    buttons = {}
    for node in screen():
        x, y, r, b = map(int, re.findall(r'\d+', node.get('bounds')))
        buttons[node.get('text')] = ((x+r)//2, (y+b)//2)

    def press(key):
        adb('shell', 'input', 'tap', *buttons[key])
        time.sleep(.35)

    game_status(backend + ' - Ready - lane 2')
    time.sleep(1)
    capture(backend + '-relay-start')
    # Hide the surface and return via Back without restarting the game.
    adb('shell', 'am', 'start', '-W', '-a', 'android.settings.SETTINGS')
    time.sleep(1)
    adb('shell', 'input', 'keyevent', 'KEYCODE_BACK')
    find('SPACE')
    time.sleep(1)
    capture(backend + '-relay-resumed')
    for name in (backend + '-relay-start', backend + '-relay-resumed'):
        with Image.open('screens/' + name + '.png') as shot:
            pixels = shot.convert('RGB').resize((180, 320))
            # Pink neon rails distinguish the scene from the Android controls.
            assert sum(r > 180 and g < 125 and b > 75 for r,g,b in pixels.getdata()) > 20, name
    print('PASS: rendered game before and after backgrounding', flush=True)
    press('SPACE')
    press('▶')
    game_status(backend + ' - Running - lane 3')
    press('SPACE')
    capture(backend + '-relay-play')
    press('Enter')
    game_status(backend + ' - Paused - lane 3')
    time.sleep(1)
    capture(backend + '-relay-pause')
    if gl:
        game_status('Relay GL renderer')
    print('PASS:', backend, 'game with touch controls', flush=True)
    press('Exit')
    adb('shell', 'input', 'keyevent', 'KEYCODE_DPAD_RIGHT')
    adb('shell', 'input', 'keyevent', 'KEYCODE_ENTER')
    time.sleep(2)


def scroll_to(label):
    for _ in range(4):
        if any(n.get('text', '').split() == label.split() for n in screen()):
            return
        adb('shell', 'input', 'swipe', 530, 1420, 530, 710, 400)
        time.sleep(.6)
    raise AssertionError(label)


home()
try:
    game(gl=True)
    home()
    adb('logcat', '-c')
    game()
    home()
    adb('logcat', '-c')
    capture('home')
    scroll_to('Calc.exe  ·  Integer calculator')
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
    scroll_to('Open Wine Notepad')
    tap('Open Wine Notepad')
    find('Keyboard')
    for attempt in range(120):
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
