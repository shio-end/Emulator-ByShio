# Shio · Emulator-ByShio

ต้นแบบ Android 0.1.0-alpha สำหรับตรวจสอบโปรแกรม Windows และทดลอง CPU x86-64 แบบจำกัดคำสั่ง ใช้งานออฟไลน์ รองรับ Android 8.0 ขึ้นไป ภาษาไทยและอังกฤษ

**รุ่นนี้ยังไม่มี Wine, Box64 หรือระบบแสดงผลเกม จึงยังเปิดเกมและโปรแกรม Windows ทั่วไปไม่ได้**

## ลองใช้งาน

1. เปิด [GitHub Actions](https://github.com/shio-end/Emulator-ByShio/actions/workflows/android.yml) เลือกรอบที่สำเร็จ แล้วดาวน์โหลด `Shio-debug` ใน Artifacts หลังล็อกอิน หรือบิลด์เองตามขั้นตอนด้านล่าง
2. แตก ZIP แล้วติดตั้ง `app-debug.apk` บนเครื่องทดสอบ รุ่น debug อาจต้องถอนรุ่นเดิมก่อนถ้าลายเซ็นต่างกัน
3. แตะ **ลองทดสอบ CPU** โปรแกรมตัวอย่างจะบวก 1 ถึง 10 ควรเห็น **EAX = 55** และ **33 คำสั่ง**
4. แตะ **เลือกไฟล์ .exe** เพื่อตรวจสถาปัตยกรรมและข้อมูลที่พบในหัวไฟล์ ถ้าต้องการลองกับไฟล์ตัวอย่าง ให้คัดลอก `app/src/main/assets/sum.pe` เป็น `sum.exe`

แอปขออ่านเฉพาะไฟล์ที่เลือกผ่าน Android Storage Access Framework ไม่มีสิทธิ์อินเทอร์เน็ต บันทึกชื่อและสรุปผลไฟล์ล่าสุดในเครื่อง ลบได้ด้วย **ล้างประวัติ** ไม่มีการคัดลอกไฟล์ลงคลังถาวร

## Build and verify

Use JDK 17, Android SDK Platform 35 and Build Tools 35.0.0. Set ANDROID_HOME or configure sdk.dir in local.properties. Android Studio can open this directory.

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Regenerate the 1 KiB PE sample with `python3 tools/sample.py`. Inspect with `objdump -d app/src/main/assets/sum.pe`. The Python script is only for sample generation.

## Scope

- **B · Compatibility planning.** PeImage reads at most the first 4 MiB of a GUI or console PE, checks machine and optional headers, maps the entry point, and looks for static D3D imports. Dynamic imports, packed files, managed AnyCPU programs and tables outside the window can give incomplete results. This is neither a security scan nor proof a program will run. Profile suggests an ARM64 runtime and a 30/60 FPS starting cap based on system RAM and advertised Vulkan version. It does not measure or change FPS. Driver features still need verification.
- **C · Interpreter.** MicroCpu models eight 32-bit registers and ZF for a subset of x64 instructions. It supports selected MOV, XOR, ADD, SUB, CMP, short jumps, NOP and a terminating RET. No stack, memory operands, host calls, JIT or native execution. Only the first 4 KiB from an eligible entry point can be interpreted, with a 10,000-step limit. For external files this is opt-in. The result describes this experiment only.
- **Next milestone.** On a real ARM64 phone, integrate version-pinned Wine and Box64 with their license notices, private per-program prefixes, a display backend and input. Verify a small Win32 GUI program first. Benchmark cold start, memory, sustained FPS and heat before recommending graphics profiles. Keep the experimental interpreter separate until differential tests establish correctness.
