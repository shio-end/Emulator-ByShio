"""Build tiny Windows GUI applications with GNU MinGW-w64 binutils, no CRT."""
from pathlib import Path
import struct
import subprocess
import tempfile

here = Path(__file__).resolve().parent
assets = here.parents[1] / "app/src/main/assets"

def wide(text):
    return (text + '\0').encode('utf-16le')

def dialog(title, height, controls):
    # Standard DLGTEMPLATE followed by DWORD-aligned DLGITEMTEMPLATE records.
    data = struct.pack('<IIHhhhhHH', 0x80c80800, 0, len(controls), 0, 0, 228, height, 0, 0)
    data += wide(title)
    for klass, ident, label, x, y, w, h, style in controls:
        data += bytes(-len(data) % 4)
        data += struct.pack('<IIhhhhHHH', 0x50000000 | style, 0, x, y, w, h, ident, 65535, klass)
        data += wide(label) + bytes(2)
    return data

BUTTON, EDIT, STATIC = 128, 129, 130
templates = {
    'Notes': dialog('Shio Notes', 178, [
        (EDIT, 101, '', 8, 8, 212, 112, 0xa11044),
        (STATIC, 102, 'UTF-16 units', 8, 127, 102, 12, 0),
        (STATIC, 103, '0', 118, 127, 102, 12, 0),
        (BUTTON, 201, 'Count', 8, 146, 102, 22, 0x10000),
        (BUTTON, 2, 'Close', 118, 146, 102, 22, 0x10000)
    ]),
    'Calc': dialog('Shio Calculator', 148, [
        (STATIC, 110, 'A', 8, 8, 102, 12, 0),
        (STATIC, 111, 'B', 118, 8, 102, 12, 0),
        (EDIT, 101, '12', 8, 21, 102, 18, 0x810080),
        (EDIT, 102, '3', 118, 21, 102, 18, 0x810080),
        *[(BUTTON, 201+i, label, 8+54*i, 48, 50, 22, 0x10000)
          for i, label in enumerate(['+', '−', '×', '÷'])],
        (STATIC, 112, 'Integer result', 8, 80, 212, 12, 0),
        (STATIC, 103, '0', 8, 94, 212, 15, 0),
        (BUTTON, 2, 'Close', 8, 117, 212, 22, 0x10000)
    ])
}

def tool(name, *args):
    subprocess.run(['x86_64-w64-mingw32-' + name, *args], cwd=tmp, check=True)

with tempfile.TemporaryDirectory() as tmp:
    for dll, exports in {
        'kernel32': 'GetModuleHandleW ExitProcess',
        'user32': 'DialogBoxIndirectParamW EndDialog GetDlgItem GetWindowTextLengthW '
                  'GetDlgItemInt SetDlgItemInt SetDlgItemTextW MessageBeep'
    }.items():
        Path(tmp, dll+'.def').write_text('LIBRARY '+dll+'.dll\nEXPORTS\n'+'\n'.join(exports.split())+'\n')
        tool('dlltool', '-d', dll+'.def', '-l', dll+'.a', '--deterministic-libraries')
    for name, template in templates.items():
        Path(tmp, 'dialog.bin').write_bytes(template)
        Path(tmp, 'error.bin').write_bytes(wide('Invalid input or overflow'))
        tool('as', '--defsym', name+'=1', '-o', 'app.o', str(here/'app.s'))
        tool('ld', '-s', '--subsystem', 'windows', '-e', 'start', '--no-insert-timestamp',
             '-o', str(assets/(name+'.exe')), 'app.o', 'kernel32.a', 'user32.a')
