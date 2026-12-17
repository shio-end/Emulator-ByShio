# Shio 0.3.0 alpha · Emulator-ByShio

แอป Android 8.0 ขึ้นไปที่อ่านและตีความคำสั่งจากไฟล์ Windows x64 ที่ใช้ Win32 บางส่วน ทำงานออฟไลน์ มีเมนูไทยและอังกฤษ

## เปิดโปรแกรมจากหน้าแรก

- **Notes.exe** พิมพ์และแก้ไขข้อความได้ กด Count เพื่อนับหน่วย UTF-16 รวมบรรทัดใหม่แบบ Windows ใช้ปุ่มของ Shio เพื่อเปิดหรือบันทึก TXT แบบ UTF-8 ได้สูงสุด 32,767 หน่วย บันทึกก่อนออกจากโปรแกรม
- **Calc.exe** ใส่จำนวนเต็ม 32 บิตสองค่าแล้วแตะบวก ลบ คูณ หรือหาร ผลหารตัดเศษเข้าหาศูนย์ ค่าที่เกินช่วงหรือหารด้วยศูนย์จะแสดงข้อผิดพลาด
- **เลือกไฟล์ .exe** จากเครื่อง เมื่อพบ x64 ที่นำเข้า user32.dll ขนาดไม่เกิน 256 KiB จะมีปุ่ม **เปิดด้วย Shio** ให้ลอง หยุดทำงานเมื่อพบคำสั่งหรือ API ที่ยังไม่รองรับ ทดลองด้วยไฟล์ [Notes.exe](app/src/main/assets/Notes.exe) หรือ [Calc.exe](app/src/main/assets/Calc.exe) ได้ หลีกเลี่ยงการกรอกข้อมูลส่วนตัวในโปรแกรมที่ไม่รู้จัก

สองโปรแกรมนี้เป็นไฟล์ PE ที่สร้างสำหรับโครงการนี้ บน Android ตัวแปลคำสั่งทำงานจากจุดเริ่มต้นของ EXE และส่งเหตุการณ์ปุ่มกลับไปยังโค้ดในไฟล์ หน้าต่างแสดงด้วย Android Views ตามโครงสร้าง DLGTEMPLATE ของโปรแกรม การอ่านและบันทึก TXT ใช้ตัวเลือกไฟล์ของ Android ผ่าน Shio

**ยังไม่รองรับเกมหรือแอป Windows ทั่วไป** ไม่มี Wine, Box64, DirectX หรือ Windows Desktop ใน APK ไม่มีตัวติดตั้ง MSI และไม่ใช่ Microsoft Notepad หรือ Calculator

## ทดลองบน Xiaomi และ POCO

ดาวน์โหลด **Shio-v0.2-debug** จาก [GitHub Actions](https://github.com/shio-end/Emulator-ByShio/actions/workflows/android.yml) รอบที่ผ่านแล้ว ล็อกอิน GitHub ก่อนดาวน์โหลด แตก ZIP แล้วติดตั้ง `app-debug.apk` บนเครื่องทดสอบ หากลายเซ็น debug เปลี่ยน Android อาจขอให้ถอนรุ่นเดิมก่อน ซึ่งจะลบข้อมูลของรุ่นนั้น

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

- ไม่มีสิทธิ์อินเทอร์เน็ต ใช้ตัวเลือกไฟล์ของ Android อ่านไม่เกิน 4 MiB แรก ตรวจหัวไฟล์ PE, สถาปัตยกรรม และ DLL ที่นำเข้าโดยตรง ไฟล์ที่แพ็กไว้ โหลด DLL ภายหลัง หรือมีตารางอยู่นอกช่วงอาจวิเคราะห์ได้ไม่ครบ ผลนี้ไม่รับรองความปลอดภัยหรือความเข้ากันได้
- โฟลเดอร์ส่วนตัวแยกตาม SHA-256 ของ URI และข้อมูลที่อ่าน บันทึกชื่อไฟล์กับโปรไฟล์ สร้างโฟลเดอร์ prefix และ cache เปล่าสำหรับอนาคต ไม่มีการคัดลอก EXE ของผู้ใช้ ไม่มีการสร้าง Wine prefix จริงใน Android และโฟลเดอร์นี้ไม่ใช่ sandbox สำหรับรันไฟล์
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

Use JDK 17, Android SDK Platform 35, Build Tools 35.0.0 and Python 3. Configure ANDROID_HOME or local.properties.

```sh
python3 tools/sample.py
python3 tools/test_bridge.py
./gradlew testDebugUnitTest lintDebug assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Tests cover synthetic device profiles, thermal and memory limits, folder isolation, ZIP contents, the Thai UI with Robolectric, and bounded PE interpretation. The ARM64 bridge test uses command doubles. The android-smoke job installs the APK and checks both apps via ADB on Android 11 x86-64. Physical Xiaomi and POCO validation and in-app Wine/Box64 integration remain outstanding.
