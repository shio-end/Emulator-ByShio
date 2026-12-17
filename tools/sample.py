"""Build an import-free PE32+ console sample. No external assembler needed."""
import struct
from pathlib import Path

image = bytearray(1024)

def put(offset, fmt, *fields):
    struct.pack_into("<" + fmt, image, offset, *fields)

put(0, "2s", b"MZ")
put(60, "I", 128)
put(128, "4sHHIIIHH", b"PE\0\0", 0x8664, 1, 0, 0, 0, 240, 0x23)
put(152, "HBBIIIIIQII", 0x20b, 1, 0, 512, 0, 0, 4096, 4096, 0x140000000, 4096, 512)
put(192, "6HIII IHH", 6, 0, 0, 0, 6, 0, 0, 8192, 512, 0, 3, 0x100)
put(224, "QQQQII", 1048576, 4096, 1048576, 4096, 0, 16)
code = bytes.fromhex(
    "31 c0 "           # xor eax,eax
    "b9 0a 00 00 00 "  # mov ecx,10
    "01 c8 "           # add eax,ecx
    "83 e9 01 "        # sub ecx,1
    "75 f9 "           # jnz back 7 bytes
    "c3"               # ret
)
put(392, "8sIIII12xI", b".text", len(code), 4096, 512, 512, 0x60000020)
image[512:512+len(code)] = code
(Path(__file__).resolve().parents[1] / "app/src/main/assets/sum.pe").write_bytes(image)

# mov eax,1 / mov ecx,6 / imul eax,ecx / dec ecx / jnz -7 / ret
factorial = bytes.fromhex("b8 01 00 00 00 b9 06 00 00 00 0f af c1 ff c9 75 f9 c3")
put(400, "I", len(factorial))
image[512:512+len(factorial)] = factorial
(Path(__file__).resolve().parents[1] / "app/src/main/assets/factorial.pe").write_bytes(image)
