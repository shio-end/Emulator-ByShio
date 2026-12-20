# Shio 1.0 Alpha · ทดลองเล่นเกม Windows บน Android

[ดาวน์โหลดจาก GitHub Actions](https://github.com/shio-end/Emulator-ByShio/actions/workflows/android.yml) เข้าสู่ระบบ GitHub แล้วเลือกบิลด์ที่ผ่านจาก main ในหัวข้อ Artifacts แตะ **Shio-1.0-arm64.apk** สำหรับ Android 8 ขึ้นไปที่รองรับ ARM64 เช่น Xiaomi Pad 7 Pro และ POCO M6 Pro รุ่น 4G หรือ 5G

## ลอง GPU กับเกม Windows ที่นำเข้าในรุ่น 1.0

1. ติดตั้ง Shio บน Android ARM64 และเผื่อพื้นที่ว่างอย่างน้อย 3 GB หากอัปเดตทับไม่ได้ ให้สำรองเซฟก่อนถอนการติดตั้ง
2. ดาวน์โหลด [**Sun Catcher แบบ ZIP**](https://github.com/shio-end/Emulator-ByShio/raw/refs/heads/main/tools/d3d9/SunCatcher.zip) สำหรับทดสอบรุ่น 64 บิต เลือก ZIP ใน Shio ได้โดยไม่ต้องแตกไฟล์ หากต้องการไฟล์ EXE โดยตรง มีทั้ง [Windows 64 บิต](https://github.com/shio-end/Emulator-ByShio/raw/refs/heads/main/tools/d3d9/SunCatcher-x86_64.exe) หรือ [Windows 32 บิต](https://github.com/shio-end/Emulator-ByShio/raw/refs/heads/main/tools/d3d9/SunCatcher-i686.exe) ไฟล์เกมแยกจาก APK ใช้ Direct3D 9 มาตรฐาน [ดูซอร์สเกม](tools/d3d9/SunCatcher.c)
3. แตะ **เพิ่มเกม · EXE หรือ ZIP** แล้วเลือกไฟล์เกมที่ดาวน์โหลดใหม่ หากมี Sun Catcher รุ่นเก่าในคลัง ให้เพิ่มไฟล์ใหม่เพื่อทดสอบบัฟเฟอร์ ภาพเกมทั้งสองรุ่นตั้งใจให้เหมือนกัน เมื่อหน้าต่างยืนยันปรากฏ ให้เลือก **ลองใช้ GPU** และแตะ **เปิด** ครั้งแรกอาจใช้เวลาหลายนาที
4. เมื่อเห็นลายลูกศรสีชมพูบนถนน กด **SPACE** เพื่อเริ่ม ใช้ **← →** เลื่อนวงแหวนไปรับผลึกทอง เก็บให้ครบ 10 ชิ้นก่อนพลาด 3 ครั้ง **SPACE** หรือ **Enter** ใช้พัก เล่นต่อ และเริ่มรอบใหม่
5. หากเกมเปิดไม่ได้หรือภาพไม่ถูกต้อง กด **ออก** แล้วเปิดเกมจากคลังโดยไม่เลือก GPU เพื่อใช้ WineD3D ไม่ต้องนำเข้าใหม่

**สิ่งที่เพิ่มในรุ่น 1.0 Alpha** เกม Direct3D 9 ที่ใช้ Vertex Buffer และ Index Buffer แยกกันสามารถส่งข้อมูลผ่าน DrawPrimitive และ DrawIndexedPrimitive ได้แล้ว เมื่อการส่งดัชนีช่วยลดข้อมูล Shio จะให้ OpenGL ES วาดจากดัชนีโดยตรง รองรับไฟล์เกม 32 และ 64 บิต และยังใช้คำสั่ง DrawPrimitiveUP กับ DrawIndexedPrimitiveUP จากรุ่นก่อนได้

**ข้อจำกัด** โหมด GPU รองรับ Direct3D 9 บางส่วน ใช้ข้อมูลจุดยอดหนึ่งสตรีม จำกัดบัฟเฟอร์รวม 8 MiB ต่อโปรเซส และใช้ภาพพื้นผิวหนึ่งชั้นไม่เกิน 256×256 ต่อภาพ ยังไม่รองรับเชดเดอร์ของเกม ภาพ DXT, mipmap หลายระดับ หรือ DirectX 10–12 เกมอาจเปิดไม่ได้หรือแสดงภาพผิด ยังไม่ได้ยืนยันกับเกมเชิงพาณิชย์หรือเครื่อง Xiaomi และ POCO จริง โหมด GPU ปิดไว้ตามค่าเริ่มต้นและจะไม่เขียนทับ d3d9.dll ของเกม สำรองเซฟและเปิดเฉพาะไฟล์ที่เชื่อถือได้

[ภาพและผลทดสอบรุ่น 1.0](docs/gpu-10.md) · [ผลรุ่น 0.9](docs/gpu-09.md) · [Sun Catcher สำหรับ Shio 0.9](https://github.com/shio-end/Emulator-ByShio/raw/1956c3095e7c3299fbe31d191eaaa8e4fa511dfa/tools/d3d9/SunCatcher.zip) · [Sun Catcher สำหรับ Shio 0.8](https://github.com/shio-end/Emulator-ByShio/raw/cce30910520759e5d7fd5164f70465bf8ee34f44/tools/d3d9/SunCatcher.zip)

## อ่านแถบสถานะขณะเล่น

- **FPS** นับเฟรมที่ Shio ส่งให้ระบบแสดงผลต่อวินาที อัปเดตทุกวินาที ไม่ใช่ตัวนับภายในเกม เมื่อภาพนิ่งอาจลดลงถึงศูนย์
- **RAM ว่าง** คือหน่วยความจำที่ Android ระบุว่ายังใช้ได้ทั้งเครื่อง **แบต** คืออุณหภูมิแบตเตอรี่ ไม่ใช่อุณหภูมิ CPU หรือ GPU ค่าทั้งสองอัปเดตทุก 5 วินาที เครื่องที่ไม่มีข้อมูลอุณหภูมิจะแสดงขีด
- แตะแถบเพื่อย่อให้เหลือ FPS หรือแตะอีกครั้งเพื่อแสดงทั้งหมด สีส้มหมายถึงระบบมีแรมเหลือน้อยหรือมีสัญญาณเตือนความร้อน

## เลือกโหมดการเล่น

- **เล่น Night Relay · OpenGL ES** ให้ Android วาดฉาก 3D จากข้อมูลสามเหลี่ยมของเกม Windows โดยตรง ตัวเกมยังทำงานผ่าน Wine และ Box64 ปุ่มนี้ใช้เส้นทางเฉพาะของ Night Relay ที่มาพร้อมแอป หากภาพไม่ขึ้น ให้ลอง **เล่น Night Relay · DirectX 9**
- **แรมเกม · อัตโนมัติ** เลือกโหมดตามอุปกรณ์และสถานะตอนเปิดเกม สำหรับเกมที่นำเข้า โหมดแรมต่ำใช้จอเสมือน 800×480 ส่วนโหมดมาตรฐานใช้ 960×540 หากเมนูถูกตัด ให้บันทึกเกม กดออก เลือกมาตรฐาน แล้วเปิดเกมใหม่ แอปจำตัวเลือกไว้สำหรับครั้งถัดไป
- **Night Relay** ใช้ 640×360 เสมอ การเลือกแรมต่ำจะลดความถี่การขอภาพ ส่วนการแสดงผลแบบ DirectX 9 ใช้ RGB565 ในโหมดประหยัด อาจเห็นแถบสีบริเวณไล่ระดับ
- หากเครื่องร้อนหรือเหลือแรมน้อย Shio จะลดความถี่การรับภาพขณะเล่น เมื่อเครื่องกลับสู่ปกติอย่างต่อเนื่อง แอปจะค่อย ๆ เพิ่มความถี่กลับโดยไม่ต้องเปิดเกมใหม่ เมื่อสลับไปแอปอื่น Shio หยุดขอภาพ แต่เกมที่นำเข้าอาจทำงานต่อ ให้บันทึกแล้วกด **ออก** เพื่อคืนแรม
- [ผลวัดหน่วยความจำรุ่น 0.7](docs/memory-07.md) และ [ผลรุ่น 0.6.1](docs/memory.md) วัดบน Linux x86-64 ยังไม่มีผลจาก Xiaomi Pad 7 Pro หรือ POCO M6 Pro เครื่องจริง

## เล่นเกมแรก

1. เผื่อพื้นที่ว่างอย่างน้อย 3 GB นอกเหนือจากขนาดไฟล์เกม แล้วติดตั้ง APK เพียงแอปเดียว ไม่ต้องใช้ Termux หรือ root
2. แตะ **เล่น Night Relay · OpenGL ES** หรือ **เล่น Night Relay · DirectX 9** ครั้งแรก Shio จะเตรียม Wine ให้อัตโนมัติ อาจใช้เวลาหลายนาที เปิดแอปค้างไว้จนเห็นฉากเกม
3. แตะ **SPACE** เพื่อออกตัว ใช้ ◀ และ ▶ เปลี่ยนเลน เก็บคริสตัลสีฟ้า หลบแผงสีแดง พยายามผ่าน 36 ด่านก่อนพลังชีวิตหมด
4. แตะ **SPACE** ระหว่างเล่นเพื่อเปิดโล่ชั่วคราว ใช้คริสตัลเติมพลังโล่ แตะ **Enter** เพื่อพักหรือเล่นต่อ เมื่อจบเกมใช้ **SPACE** เริ่มรอบใหม่

![ภาพจากเกม Night Relay ที่รันบน Wine บน Linux](docs/night-relay.png)

Night Relay เป็นเกม Windows x64 ของโครงการ เลือกวาดโมเดลสามมิติผ่าน Direct3D 9 หรือ OpenGL ES ได้ มีระบบความลึกของภาพและกล้องมุมมองบุคคลที่สาม เกมใช้ Wine และ Box64 ใน APK เต็ม ไฟล์ [Relay.exe](app/src/main/assets/Relay.exe) มี [ซอร์สโค้ด C](tools/game/relay.c) และ [สคริปต์ประกอบเกม](tools/game/build.sh) สำหรับ MinGW-w64

**การทดสอบ** บน Linux ARM64 ผ่าน Box64 เกม Night Relay ทั้งรุ่น 64 บิตที่มากับแอปและรุ่น 32 บิตที่เปิดจากโฟลเดอร์เกมแสดงฉาก 3D เริ่มเล่น เปลี่ยนเลน ใช้โล่ และพักเกมได้ รุ่น 32 บิตใช้ WoW64 ที่ยังอยู่ระหว่างทดลอง ส่วนการทดสอบบน Android ใช้เครื่องจำลอง x86-64 และเกม 64 บิต ยังไม่ได้วัดความเร็วหรือทดสอบบน Xiaomi และ POCO เครื่องจริง

## เพิ่มเกมของคุณ

- แตะ **เพิ่มเกม · EXE หรือ ZIP** เลือกเกม Windows แบบพกพา x86 หรือ x64 หากมีไฟล์ DLL หรือโฟลเดอร์ข้อมูล ให้นำเข้าทั้งโฟลเดอร์ในรูปแบบ ZIP โดยรักษาโครงสร้างเดิม รองรับ ZIP ปกติแบบไม่เข้ารหัส ขนาดหลังแตกไม่เกิน 1 GiB สูงสุด 4,096 รายการและ 32 ไฟล์ EXE
- หากมีหลาย EXE ให้เลือกไฟล์เริ่มเกม แล้วกด **เปิด** เฉพาะเมื่อเชื่อถือเกมนั้น สำเนาเกมจะอยู่บนหน้าแรก แต่ละเกมมีพื้นที่ Wine แยกกันและอาจใช้พื้นที่เพิ่มหลายร้อย MB กด × ข้างเกมเพื่อลบสำเนาพร้อมเซฟและการตั้งค่าในเครื่อง ไฟล์ต้นฉบับยังอยู่
- ปุ่มลูกศรกดค้างและกดพร้อมกันได้ แตะ **WASD** เพื่อสลับรูปแบบการเดิน มีปุ่ม Ctrl, E, Space, Enter, Esc และส่งข้อความด้วย ⌨ แตะบนภาพเพื่อคลิกเมาส์ กดค้างเพื่อคลิกขวา หากเกมไม่รับปุ่ม ให้ลองแตะบนหน้าต่างเกมก่อน
- แนะนำให้ทดลองเกม DirectX 9 รุ่นเก่าแบบออฟไลน์ เลือกโหมดหน้าต่างที่ 640×480 หรือขนาดที่พอดีกับจอเสมือนที่เลือก ตั้งรายละเอียดต่ำ ปิดเงาและเอฟเฟกต์หนัก ๆ บันทึกเกมก่อนกด **ออก** การหยุด Wine ทันทีอาจทำให้ข้อมูลสูญหาย

**โหมดปกติของเกมที่นำเข้า** WineD3D แปลง Direct3D เป็น OpenGL แล้วใช้ Mesa llvmpipe วาดด้วย CPU ภายใน Xvfb ขนาด 800×480 หรือ 960×540 ประสิทธิภาพขึ้นกับอุปกรณ์และเกม ไม่มีการเร่งผ่าน GPU โดยตรง ไม่มี DXVK หรือเสียง ยังไม่ยืนยัน DirectX 10–12 เกมที่ต้องใช้บริการออนไลน์ ระบบป้องกันการโกง ตัวติดตั้ง หรือไลบรารีเพิ่มเติมอาจเปิดไม่ได้ Shio ไม่ขอสิทธิ์อินเทอร์เน็ตหรือเข้าถึงไฟล์ทั้งเครื่อง

**การอัปเดต** ลายเซ็น APK ทดสอบอาจต่างจากรุ่นที่ติดตั้งไว้ หาก Android ขอให้ถอนการติดตั้ง สำรองข้อมูลก่อน เพราะการถอนแอปจะลบเกมและเซฟภายใน Shio

## เปิดโปรแกรมจากหน้าแรก

- **Notes.exe** พิมพ์และแก้ไขข้อความได้ กด Count เพื่อนับหน่วย UTF-16 รวมบรรทัดใหม่แบบ Windows ใช้ปุ่มของ Shio เพื่อเปิดหรือบันทึก TXT แบบ UTF-8 ได้สูงสุด 32,767 หน่วย บันทึกก่อนออกจากโปรแกรม
- **Calc.exe** ใส่จำนวนเต็ม 32 บิตสองค่าแล้วแตะบวก ลบ คูณ หรือหาร ผลหารตัดเศษเข้าหาศูนย์ ค่าที่เกินช่วงหรือหารด้วยศูนย์จะแสดงข้อผิดพลาด
- **เลือกไฟล์ .exe** จากเครื่อง เมื่อพบ x64 ที่นำเข้า user32.dll ขนาดไม่เกิน 256 KiB จะมีปุ่ม **เปิดด้วย Shio** ให้ลอง หยุดทำงานเมื่อพบคำสั่งหรือ API ที่ยังไม่รองรับ ทดลองด้วยไฟล์ [Notes.exe](app/src/main/assets/Notes.exe) หรือ [Calc.exe](app/src/main/assets/Calc.exe) ได้ หลีกเลี่ยงการกรอกข้อมูลส่วนตัวในโปรแกรมที่ไม่รู้จัก

สองโปรแกรมนี้เป็นไฟล์ PE ที่สร้างสำหรับโครงการนี้ บน Android ตัวแปลคำสั่งทำงานจากจุดเริ่มต้นของ EXE และส่งเหตุการณ์ปุ่มกลับไปยังโค้ดในไฟล์ หน้าต่างแสดงด้วย Android Views ตามโครงสร้าง DLGTEMPLATE ของโปรแกรม การอ่านและบันทึก TXT ใช้ตัวเลือกไฟล์ของ Android ผ่าน Shio

**ยังไม่รองรับ MSI** ไม่มีการรับรองว่า EXE ทุกไฟล์จะเปิดได้ Notes และ Calc เป็นโปรแกรมของโครงการ ส่วน Wine Notepad เป็นโปรแกรมจาก Wine

## ทดลองบน Xiaomi และ POCO

| เครื่อง | GPU ตามรุ่น | จอเกมนำเข้าเมื่อเลือกอัตโนมัติและแรมเพียงพอ |
| --- | --- | --- |
| Xiaomi Pad 7 Pro | Adreno 735 | 960×540 |
| POCO M6 Pro 4G | Mali-G57 | 800×480 |
| POCO M6 Pro 5G | Adreno 613 | 800×480 |

เมื่อเล่นเกม แอปขอภาพทุก 33 มิลลิวินาทีในโหมดปกติ หรือ 50 มิลลิวินาทีในโหมดประหยัด ที่หน้าแรก ค่า FPS และความละเอียดของโปรไฟล์ Auto ใช้กับชุดทดสอบ Linux ที่ส่งออก ส่วนปุ่ม **แรมเกม** ใช้กับการเล่นใน Shio

1. ตรวจชื่อรุ่น ชิป GPU และ Vulkan ใน **อุปกรณ์ของคุณ** แอปอ่านชื่อ GPU จาก OpenGL ES เมื่อทำได้ และแสดงข้อมูลอ้างอิงเมื่ออ่านไม่ได้ รุ่นที่ระบุไม่ได้จะใช้ค่าทั่วไป
2. แตะ **ลองทดสอบ CPU** ควรเห็น EAX เท่ากับ 55 ใน 33 คำสั่ง และ 720 ใน 21 คำสั่ง
3. แตะ **เลือกไฟล์ .exe** เพื่อวิเคราะห์ส่วนต้นไฟล์และสร้างพื้นที่แยก แตะ **เปลี่ยนโปรไฟล์** เพื่อเลือก Auto, Eco, Balanced (720p 45 FPS) หรือ Performance เลือกไฟล์เดิมซ้ำเพื่อเรียกค่าที่บันทึกไว้
4. แตะ **จัดการพื้นที่โปรแกรม** เพื่อลบโฟลเดอร์ที่ไม่ต้องการ ไฟล์ต้นฉบับยังอยู่

ระหว่างแอปอยู่เบื้องหน้า ระบบตรวจ RAM ว่าง สถานะความร้อนของ Android (เวอร์ชัน 10 ขึ้นไป) และอุณหภูมิ **แบตเตอรี่** ทุก 5 วินาที เมื่อระบบแจ้งความร้อนระดับปานกลางขึ้นไป หน่วยความจำต่ำ หรือ RAM ว่างต่ำกว่า 1 GiB แอปแนะนำ Eco ชั่วคราวโดยเก็บค่าที่เลือกไว้ การเปลี่ยนแปลงไม่ส่งผลย้อนหลังต่อชุดที่ส่งออกไปแล้ว

## ขอบเขตและความเป็นส่วนตัว

- Shio เปิด PRoot จากไฟล์ที่ติดตั้งพร้อม APK และใช้ Wine 10 WoW64 กับ Box64 0.3.4 บน ARM64 แอปสื่อสารกับกระบวนการลูกผ่าน stdin และ stdout ภายในเครื่อง ไม่มีการเปิดพอร์ตเซิร์ฟเวอร์
- เมนูเลือกไฟล์ .exe สำหรับโปรแกรมเดี่ยวไม่เกิน 128 MiB อ่านข้อมูลส่วนต้นสูงสุด 4 MiB เพื่อตรวจส่วนหัว PE และ DLL ที่นำเข้าโดยตรง หลังยืนยันเปิดด้วย Wine แอปจะอ่านไฟล์ใหม่ ตรวจสอบข้อมูลส่วนต้น แล้วส่งสำเนาชั่วคราวไปที่ระบบภายในและตรวจ SHA-256
- PRoot และ Wine ไม่รับประกันการแยกโปรแกรมอันตราย โปรแกรมอาจอ่านหรือแก้ข้อมูลอื่นของ Shio ได้ ไฟล์ที่บันทึกใน Wine อยู่ในพื้นที่ส่วนตัว wine-home/.local/share/shio4 ตามรหัสแยกสำหรับแต่ละเกมที่นำเข้า หรือ SHA-256 ของโปรแกรมเดี่ยว การลบโปรไฟล์จากเมนูจัดการไม่ได้ลบ Wine prefix การถอนแอปจะลบข้อมูลทั้งหมดของ Shio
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
python3 tools/d3d9/test_session.py
./gradlew testDebugUnitTest lintDebug assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Running Gradle alone on a clean tree produces a small developer build with only the Kotlin interpreter. To replace any runtime component or rebuild it from source, see [notices and sources](tools/runtime/NOTICE.md), [Linux build](tools/runtime/install.sh), [Android package checksums](tools/runtime/android.sha256) and [packaging](tools/runtime/package.py). The full APK contains the Debian source index in assets/runtime/packages.tsv and license files under assets/runtime and inside system.zip.

The Windows game can be rebuilt with `CC=x86_64-w64-mingw32-gcc-posix sh tools/game/build.sh` (GCC 14.2, binutils 2.44). Rebuild both the bundled game and the extra 32-bit test fixture with `CC=x86_64-w64-mingw32-gcc-posix CC32=i686-w64-mingw32-gcc-posix sh tools/game/build.sh --both`. The ARM64 workflow exercises Direct3D 9, the dedicated Relay scene stream, a 32-bit game at 800×480, and Wine Notepad in a Debian container. Android tests check each renderer before and after the activity is hidden and verify game controls. Android automation uses a separate x86-64 APK with debug logging enabled only for that test. These checks do not verify the ARM64 Android path on physical Xiaomi or POCO hardware.


Build the two Windows adapters and standalone sample EXEs with `sh tools/d3d9/build.sh` using MinGW-w64 GCC 14.2 POSIX for x86_64 and i686. The APK embeds both adapters. The two Sun Catcher executables stay outside the APK. The Android smoke test requests a ZIP through the system file picker. If DocumentsUI stays open, the test reports a warning, seeds a verified copy in the test app and checks library launch separately. Robolectric also supplies a standalone EXE via a document result and checks the copied bytes and GPU prompt.

To test the actual x64 adapter in a private Wine prefix with an X display, build this standalone checker in an empty directory. The program exercises texture formats, slot limits, read-only locks, partial updates, vertex and index buffers, draw offsets, bounds, reset and release. Set SHIO_WINE to the path to wine64.

```sh
check_dir=$(mktemp -d)
x86_64-w64-mingw32-gcc-posix -Os -Wall -Wextra -Werror tools/d3d9/test_texture.c -o "$check_dir/check.exe" -ld3d9
cp app/src/main/assets/runtime/shio9-x86_64.dll "$check_dir/d3d9.dll"
WINEPREFIX="$check_dir/prefix" WINEDLLOVERRIDES='mscoree,mshtml=;d3d9=n' "$SHIO_WINE" "$check_dir/check.exe"
```
