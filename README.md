# Shio 0.5.0 Alpha · โปรแกรม Windows บน Android ในแอปเดียว

[ดาวน์โหลดจาก GitHub Actions](https://github.com/shio-end/Emulator-ByShio/actions/workflows/android.yml) เข้าสู่ระบบ GitHub แล้วเลือกบิลด์ที่ผ่านจาก main ในหัวข้อ Artifacts แตะ **Shio-0.5-arm64.apk** สำหรับ Android 8 ขึ้นไปที่รองรับ ARM64 เช่น Xiaomi Pad 7 Pro และ POCO M6 Pro รุ่น 4G หรือ 5G

## เริ่มใช้งาน

1. เผื่อพื้นที่ภายในเครื่องอย่างน้อย 3 GB แล้วติดตั้ง APK ของ Shio
2. เปิดแอป กด **เปิด Wine Notepad** เพื่อทดลอง ครั้งแรกจะมีแถบแสดงการเตรียมไฟล์อัตโนมัติ รอสักครู่โดยเปิดแอปค้างไว้ เมื่อเสร็จแล้วครั้งถัดไปจะใช้ไฟล์เดิม
3. หากต้องการเปิดโปรแกรมของตัวเอง ให้แตะ **เลือกไฟล์ .exe** → **เปิดใน Shio ด้วย Wine** → **เปิด** ใช้เฉพาะโปรแกรม x64 ไฟล์เดียวที่เชื่อถือได้ ขนาดไม่เกิน 128 MiB แอปจะไม่คัดลอกไฟล์ข้างเคียง

ไม่ต้องติดตั้ง Termux หรือใช้คำสั่งใด ๆ หลังดาวน์โหลดแล้วใช้งานออฟไลน์ได้ แอปไม่ขอสิทธิ์อินเทอร์เน็ตหรือเข้าถึงไฟล์ทั้งเครื่อง หากต้องการใช้แค่ Notes และ Calc สามารถเปิดได้ทันทีโดยไม่ต้องเตรียม Wine

**การควบคุม** แตะเพื่อคลิก แตะสองครั้งเพื่อเปิด กดค้างเพื่อคลิกขวา กด **แป้นพิมพ์** เพื่อส่งข้อความสั้น แนะนำให้ลองภาษาอังกฤษก่อน ภาษาไทยใน Wine ยังไม่ผ่านการทดสอบ กด **ออก** เพื่อกลับหน้าแรก บันทึกงานก่อนออกเสมอ

**ข้อจำกัด** รุ่นทดลองสำหรับโปรแกรมหน้าต่างเบา ๆ แสดงภาพ 960×540 ด้วย Xvfb ยังไม่มีการเร่งกราฟิกด้วย GPU, DXVK, เสียง หรือระบบควบคุมเกม โปรไฟล์ที่แนะนำยังไม่เปลี่ยนความละเอียดและ FPS ของ Wine อุปกรณ์ที่จำกัด PRoot หรือการสร้างกระบวนการอาจเปิด Wine ไม่ได้

**หากใช้ v0.4 อยู่** Shio รุ่นใหม่ไม่ใช้ไฟล์เดิมใน Termux และไม่ลบไฟล์เหล่านั้น สำรองเอกสารที่ต้องการเก็บไว้ก่อนเปลี่ยนรุ่น หากตั้งค่า Termux สำหรับ Shio ไว้และไม่ได้ใช้กับแอปอื่นแล้ว สามารถปิดการเรียกคำสั่งจากแอปภายนอกได้ ลายเซ็นของ APK ทดสอบอาจเปลี่ยนในแต่ละบิลด์ หาก Android ขอให้ถอนการติดตั้ง ให้สำรองข้อมูลก่อน เพราะการถอน Shio จะลบทุกไฟล์ในพื้นที่ของแอป

## เปิดโปรแกรมจากหน้าแรก

- **Notes.exe** พิมพ์และแก้ไขข้อความได้ กด Count เพื่อนับหน่วย UTF-16 รวมบรรทัดใหม่แบบ Windows ใช้ปุ่มของ Shio เพื่อเปิดหรือบันทึก TXT แบบ UTF-8 ได้สูงสุด 32,767 หน่วย บันทึกก่อนออกจากโปรแกรม
- **Calc.exe** ใส่จำนวนเต็ม 32 บิตสองค่าแล้วแตะบวก ลบ คูณ หรือหาร ผลหารตัดเศษเข้าหาศูนย์ ค่าที่เกินช่วงหรือหารด้วยศูนย์จะแสดงข้อผิดพลาด
- **เลือกไฟล์ .exe** จากเครื่อง เมื่อพบ x64 ที่นำเข้า user32.dll ขนาดไม่เกิน 256 KiB จะมีปุ่ม **เปิดด้วย Shio** ให้ลอง หยุดทำงานเมื่อพบคำสั่งหรือ API ที่ยังไม่รองรับ ทดลองด้วยไฟล์ [Notes.exe](app/src/main/assets/Notes.exe) หรือ [Calc.exe](app/src/main/assets/Calc.exe) ได้ หลีกเลี่ยงการกรอกข้อมูลส่วนตัวในโปรแกรมที่ไม่รู้จัก

สองโปรแกรมนี้เป็นไฟล์ PE ที่สร้างสำหรับโครงการนี้ บน Android ตัวแปลคำสั่งทำงานจากจุดเริ่มต้นของ EXE และส่งเหตุการณ์ปุ่มกลับไปยังโค้ดในไฟล์ หน้าต่างแสดงด้วย Android Views ตามโครงสร้าง DLGTEMPLATE ของโปรแกรม การอ่านและบันทึก TXT ใช้ตัวเลือกไฟล์ของ Android ผ่าน Shio

**ยังไม่รองรับเกมหรือ MSI** ไม่มีการรับรองว่า EXE ทุกไฟล์จะเปิดได้ Notes และ Calc เป็นโปรแกรมของโครงการ ส่วน Wine Notepad เป็นโปรแกรมจาก Wine

## ทดลองบน Xiaomi และ POCO

| เครื่อง | GPU ที่คาดตามรุ่น | Auto เมื่อมีทรัพยากรเพียงพอ |
| --- | --- | --- |
| Xiaomi Pad 7 Pro | Adreno 735 | Performance · 1280×720 · 60 FPS |
| POCO M6 Pro 4G | Mali-G57 | Eco · 960×540 · 30 FPS |
| POCO M6 Pro 5G | Adreno 613 | Eco · 960×540 · 30 FPS |

1. ตรวจชื่อรุ่น ชิป GPU และ Vulkan ใน **อุปกรณ์ของคุณ** แอปอ่านชื่อ GPU จาก OpenGL ES เมื่อทำได้ และแสดงข้อมูลอ้างอิงเมื่ออ่านไม่ได้ รุ่นที่ระบุไม่ได้จะใช้ค่าทั่วไป
2. แตะ **ลองทดสอบ CPU** ควรเห็น EAX เท่ากับ 55 ใน 33 คำสั่ง และ 720 ใน 21 คำสั่ง
3. แตะ **เลือกไฟล์ .exe** เพื่อวิเคราะห์ส่วนต้นไฟล์และสร้างพื้นที่แยก แตะ **เปลี่ยนโปรไฟล์** เพื่อเลือก Auto, Eco, Balanced (720p 45 FPS) หรือ Performance เลือกไฟล์เดิมซ้ำเพื่อเรียกค่าที่บันทึกไว้
4. แตะ **จัดการพื้นที่โปรแกรม** เพื่อลบโฟลเดอร์ที่ไม่ต้องการ ไฟล์ต้นฉบับยังอยู่

ระหว่างแอปอยู่เบื้องหน้า ระบบตรวจ RAM ว่าง สถานะความร้อนของ Android (เวอร์ชัน 10 ขึ้นไป) และอุณหภูมิ **แบตเตอรี่** ทุก 5 วินาที เมื่อระบบแจ้งความร้อนระดับปานกลางขึ้นไป หน่วยความจำต่ำ หรือ RAM ว่างต่ำกว่า 1 GiB แอปแนะนำ Eco ชั่วคราวโดยเก็บค่าที่เลือกไว้ การเปลี่ยนแปลงไม่ส่งผลย้อนหลังต่อชุดที่ส่งออกไปแล้ว

## ขอบเขตและความเป็นส่วนตัว

- Shio เปิด PRoot จากไฟล์ที่ติดตั้งพร้อม APK และใช้ Wine 10 WoW64 กับ Box64 0.3.4 บน ARM64 แอปสื่อสารกับกระบวนการลูกผ่าน stdin และ stdout ภายในเครื่อง ไม่มีการเปิดพอร์ตเซิร์ฟเวอร์
- ตัวเลือกไฟล์ Android อ่านข้อมูลสูงสุด 4 MiB เพื่อตรวจส่วนหัว PE และ DLL ที่นำเข้าโดยตรง หลังยืนยันเปิดด้วย Wine แอปจะอ่านไฟล์ใหม่ ตรวจสอบข้อมูลส่วนต้น แล้วส่งสำเนาชั่วคราวไปที่ระบบภายในและตรวจ SHA-256
- PRoot และ Wine ไม่รับประกันการแยกโปรแกรมอันตราย โปรแกรมอาจอ่านหรือแก้ข้อมูลอื่นของ Shio ได้ ไฟล์ที่บันทึกใน Wine อยู่ในพื้นที่ส่วนตัว wine-home/.local/share/shio4 ตาม SHA-256 ของโปรแกรม การลบโปรไฟล์จากเมนูจัดการไม่ได้ลบ Wine prefix การถอนแอปจะลบข้อมูลทั้งหมดของ Shio
- การ์ดกราฟิกที่รองรับ Vulkan ยังต้องตรวจคุณสมบัติไดรเวอร์เพิ่มเติม Turnip เป็นเพียงตัวเลือกสำหรับทดสอบบน Adreno 735 ส่วน Mali ใช้ไดรเวอร์ระบบและเสนอ WineD3D สำหรับ Direct3D 9–11 แอปไม่ติดตั้งหรือเปลี่ยนไดรเวอร์
- MicroCpu จำลองรีจิสเตอร์ 32 บิตแปดตัวและ ZF สำหรับคำสั่งบางรูปแบบ ได้แก่ MOV, XOR, ADD, SUB, CMP, IMUL, INC, DEC, short jumps, NOP และ RET อ่านได้ไม่เกิน 4 KiB จากจุดเริ่มต้นของไฟล์ x64 ที่ผ่านเงื่อนไข จำกัด 10,000 คำสั่ง ไม่มีหน่วยความจำจำลอง สแตก JIT หรือ Windows API การทดลองกับไฟล์ภายนอกต้องกดเริ่มเอง

## Win32 implementation and limits

The GUI interpreter is separate from the v0.2 register demo. WinImage bounds file size at 256 KiB and mapped image size at 1 MiB. DialogCpu interprets selected Win64 integer instructions with an 8 KiB guest stack. Each event has a 64-step API budget and a 4,096-instruction limit between imports. Unsupported instructions, unknown imports, TLS and delayed imports fail closed. This is experimental and incomplete. Control layout is responsive and only a subset of styles and events is implemented.

Supported calls include DialogBoxIndirectParamW with standard button, edit and static controls, EndDialog, GetDlgItem, GetDlgItemInt, SetDlgItemInt, SetDlgItemTextW, GetWindowTextLengthW, MessageBeep (Android click sound), limited MessageBoxA/W, GetModuleHandleW and ExitProcess. No native guest code executes. The text picker is a host feature, outside the guest API.

The source files in tools/win32 build both GUI binaries using Python 3 and GNU MinGW-w64 binutils (tested with 2.44). Run `python3 tools/win32/build.py` with x86_64-w64-mingw32-as, dlltool and ld in PATH. The checked-in files also run independently on x86-64 Wine with an X display. The test suite modifies ADD to SUB in memory and verifies that clicking the same button produces a different answer.

## Optional external Linux bridge

**ส่งออกชุดทดสอบ Linux ARM64** creates a ZIP containing only `run.sh`, `profile.txt` and the generated `sum.exe`. It excludes the selected file, filename and source URI. The script runs outside Android. It requires Linux ARM64 with an existing compatible Box64 and x86-64 Wine setup including support for Wine subprocesses. Native x86-64 Linux can run the same check without Box64. Set WINE64 to the absolute path of the x64 Wine loader if wine64 is not in PATH.

After extracting the ZIP on that host, run:

```sh
sh run.sh --check
sh run.sh --demo
# Optional, with a working display and a trusted file on the Linux host
sh run.sh --run "/path/to/trusted.exe"
```

The demo expects exit status 55. The launcher sets per-ID WINEPREFIX and XDG_CACHE_HOME under ~/.local/share/shio, requests a Wine virtual desktop and sets DXVK_FRAME_RATE for installations using DXVK. It does not install DLLs, WoW64, graphics layers or drivers. Wine can access host files. Use only trusted programs. Deleting the Android folder does not remove the exported kit or Linux prefix.

## Build and verification

Use JDK 17, Android SDK Platform 35, Build Tools 35.0.0 and Python 3.11 or newer. Configure ANDROID_HOME or local.properties. The GitHub Actions workflow builds a self-contained APK. For a local build, compile the Wine loader on Ubuntu 24.04 x86-64 with gcc, bison, flex and make. Copy app/build/loader to the same checkout on a Linux ARM64 host with Docker, dpkg-deb and curl. Run build.sh there, then copy app/build/standalone to the Android build machine. The x86-64 Linux build produces a test-only x86-64 Android payload without Box64.

```sh
bash tools/runtime/loader.sh  # x86-64 Linux
bash tools/runtime/build.sh   # ARM64 Linux
python3 tools/sample.py
python3 tools/test_bridge.py
./gradlew testDebugUnitTest lintDebug assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Running Gradle alone on a clean tree produces a small developer build with only the Kotlin interpreter. To replace any runtime component or rebuild it from source, see [notices and sources](tools/runtime/NOTICE.md), [Linux build](tools/runtime/install.sh), [Android package checksums](tools/runtime/android.sha256) and [packaging](tools/runtime/package.py). The full APK contains the Debian source index in assets/runtime/packages.tsv and license files under assets/runtime and inside system.zip.

The ARM64 workflow opens the Wine Notepad command and transfers a standalone notepad.exe in a Debian container. Android automation uses a separate x86-64 APK with debug logging enabled only for that test. These checks do not verify the ARM64 Android path on physical Xiaomi or POCO hardware.
