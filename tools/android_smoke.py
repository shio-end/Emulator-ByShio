"""Black-box smoke test for an English Android emulator with the debug APK installed."""
from pathlib import Path
from zipfile import ZipFile
from PIL import Image
import re
import subprocess
import time
import xml.etree.ElementTree as ET


def adb(*args):
    return subprocess.check_output(['adb', *map(str, args)], timeout=60)


def screen(all_apps=False):
    adb('shell', 'uiautomator', 'dump', '/sdcard/shio-test.xml')
    tree = ET.fromstring(adb('exec-out', 'cat', '/sdcard/shio-test.xml'))
    return [n for n in tree.iter('node') if all_apps or n.get('package') == 'dev.shio.emulator.smoke']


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


def tap_node(node):
    x,y,r,b = map(int,re.findall(r'\d+',node.get('bounds')))
    adb('shell','input','tap',(x+r)//2,(y+b)//2)
    time.sleep(.7)


def imported():
    archive = Path('tools/d3d9/SunCatcher.zip')
    with ZipFile(archive) as bundle:
        assert bundle.read('SunCatcher.exe') == Path('tools/d3d9/SunCatcher-x86_64.exe').read_bytes()
    adb('push',archive,'/sdcard/Download/SunCatcher.zip')
    assert adb('exec-out','cat','/sdcard/Download/SunCatcher.zip') == archive.read_bytes()
    adb('shell','am','broadcast','-a','android.intent.action.MEDIA_SCANNER_SCAN_FILE',
        '-d','file:///sdcard/Download/SunCatcher.zip')
    time.sleep(2)
    scroll_to('Add game  ·  EXE or ZIP')
    tap('Add game  ·  EXE or ZIP')
    # DocumentsUI may expose the grid underneath its navigation drawer.
    # Wait for the Shio dialog before considering a tap successful.
    taps = 0
    for attempt in range(10):
        nodes = screen(True)
        if any(n.get('package') == 'dev.shio.emulator.smoke' and
               'Try GPU' in n.get('text','') for n in nodes):
            print('PASS: Android document picker import',flush=True)
            break
        if any('Could not import' in n.get('text','') for n in nodes):
            raise AssertionError('Shio rejected the document from the system picker')
        if any(n.get('package') == 'dev.shio.emulator.smoke' for n in nodes):
            time.sleep(1)
            continue
        confirm = next((n for n in nodes if n.get('text','').lower() in ('open','select','ok')),None)
        if taps and confirm is not None:
            tap_node(confirm)
            continue
        item = next((n for n in nodes if 'SunCatcher' in n.get('text','') or
                     'SunCatcher' in n.get('content-desc','')),None)
        if item is not None:
            view = next((n for n in nodes if n.get('content-desc') == 'List view'),None)
            if view is not None:
                tap_node(view)
                continue
            print('DocumentsUI item',item.get('text'),item.get('bounds'),flush=True)
            x,y,r,b = map(int,re.findall(r'\d+',item.get('bounds')))
            taps += 1
            if taps == 1:
                capture('picker-contents')
            if taps == 2:
                adb('shell','input','tap',650,(y+b)//2)
            elif taps == 3:
                adb('shell','input','keyevent','KEYCODE_DPAD_DOWN','KEYCODE_DPAD_CENTER')
            elif taps == 4:
                adb('shell','input','swipe',350,(y+b)//2,350,(y+b)//2,800)
            else:
                adb('shell','input','tap',(x+r)//2,(y+b)//2)
            time.sleep(1)
            continue
        menu = next((n for n in nodes if n.get('text')=='Downloads'),None)
        if menu is None:
            menu = next((n for n in nodes if n.get('content-desc') in
                         ('Show roots','Open navigation drawer','Show navigation drawer')),None)
        if menu is not None:
            tap_node(menu)
        time.sleep(1)
    else:
        capture('picker')
        # Only use a seeded library if the system picker itself remains open.
        # Never mask errors in Shio after the activity receives a document.
        assert any('documentsui' in n.get('package','').lower() for n in nodes)
        print('::warning::System picker did not return a document. Testing library launch only.',flush=True)
        pkg = 'dev.shio.emulator.smoke'
        adb('shell','input','keyevent','KEYCODE_BACK')
        adb('shell','am','force-stop','com.android.documentsui')
        adb('shell','am','force-stop',pkg)
        root = 'no_backup/games/' + 'b'*64
        adb('shell','run-as',pkg,'mkdir','-p',root+'/files')
        source = Path('tools/d3d9/SunCatcher-x86_64.exe')
        for path,data in [('files/SunCatcher.exe', source.read_bytes()),
                          ('launch.txt', b'SunCatcher.exe\nSunCatcher.exe\n')]:
            dest = root + '/' + path
            subprocess.run(['adb','shell','-T',f"run-as {pkg} sh -c 'cat > {dest}'"],
                           input=data,check=True,timeout=30)
            assert adb('exec-out','run-as',pkg,'cat',dest) == data, path
        home()
        scroll_to('▶  SunCatcher.exe')
        tap('▶  SunCatcher.exe')
    find('SunCatcher.exe')
    capture('imported-confirm')
    tap_node(next(n for n in screen() if 'Try GPU' in n.get('text','')))
    tap_node(next(n for n in screen() if n.get('text','').lower()=='open'))
    game_status('Shio imported D3D9 frame')
    time.sleep(2)
    capture('imported-start')
    game_buttons = {n.get('text'):n for n in screen()}
    tap_node(game_buttons['SPACE'])
    tap_node(game_buttons['→'])
    time.sleep(.4)
    capture('imported-play')
    readings = [n.get('text') for n in screen() if 'FPS' in n.get('text','')]
    assert any(re.search(r'[1-9]\d* FPS',s) and 'RAM' in s and 'Battery' in s for s in readings), readings
    # Restrict color checks to the scene, excluding Android's controls and meter.
    # The striped sun blends to peach when the screenshot is downsampled.
    for stage in ('start','play'):
        with Image.open('screens/imported-' + stage + '.png') as shot:
            w,h = shot.size
            road = shot.crop((0, int(h*.53), w, int(h*.61))).convert('RGB')
            # Pink lane markers exist only in the D3D9 texture, never in vertex colors.
            pink = sum(r>225 and g<90 and 115<b<180 for r,g,b in road.getdata())
            assert pink > 600, (stage,pink)
            print('PASS: textured lane markers', stage, pink, flush=True)
            image = shot.convert('RGB').resize((180,320))
            sun = image.crop((60,112,120,140))
            assert sum(r>220 and g>90 and b<190 for r,g,b in sun.getdata())>200, stage
            ring = image.crop((0,164,180,200))
            xs = [i%180 for i,(r,g,b) in enumerate(ring.getdata()) if r<100 and g>205 and b>180]
            assert len(xs)>50, stage
            center = sum(xs)/len(xs)
            if stage == 'start':
                assert 80<center<100, center
            else:
                assert center>115, center
    print('PASS: imported D3D9 game, OpenGL ES and live stats',readings,flush=True)
    tap('Exit')
    adb('shell','input','keyevent','KEYCODE_DPAD_RIGHT')
    adb('shell','input','keyevent','KEYCODE_ENTER')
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
    imported()
    home()
    adb('logcat', '-c')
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
