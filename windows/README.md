# PubPab สำหรับ Windows

แอป PubPab บน Windows 10/11 สร้างด้วย [Tauri 2](https://tauri.app)

หน้าต่างแอปเปิดหน้าเว็บ [pubpab.olilo.online](https://pubpab.olilo.online) ตัวจริง หน้าตาและฟีเจอร์จึงตรงกับเว็บเสมอ
ฝั่ง Rust เพิ่มสิ่งที่ browser ทำไม่ได้ให้

- **แชร์ไฟล์ผ่าน LAN** ลากไฟล์เข้าหน้าต่างหรือกดปุ่มแนบไฟล์ แอปเปิด HTTP server ในเครื่อง (port 47823) แล้วประกาศลิงก์ LAN เข้าห้อง เครื่องอื่นในวง Wi-Fi เดียวกันโหลดได้เร็วเต็ม Wi-Fi
- **รับไฟล์จากแอปอื่น** แอปโหลดลิงก์ LAN เองลง `Downloads\PubPab`
- **ยังใช้กับเว็บได้ครบ** ไฟล์จากหน้าเว็บรับผ่าน WebRTC แล้วบันทึกลงโฟลเดอร์เดียวกัน ส่วนคนที่ต่อ LAN ไม่ได้ก็ขอไฟล์จากแอปผ่าน WebRTC ได้

ครั้งแรกที่แชร์ไฟล์ Windows จะถามเรื่อง firewall ให้กด **อนุญาต** สำหรับเครือข่ายส่วนตัว (Private) ไม่งั้นเครื่องอื่นโหลดผ่าน LAN ไม่ได้

## โครงสร้าง

| โฟลเดอร์ | หน้าที่ |
|---|---|
| [`lan/`](lan/) | crate `pubpab-lan`: LAN server (Range, CORS, Private Network Access), ตัวโหลดที่ลองทุกลิงก์พร้อมกัน, ตรวจลิงก์แบบเดียวกับ `shared/lan.ts` |
| [`src-tauri/`](src-tauri/) | ตัวแอป: หน้าต่าง, คำสั่งที่หน้าเว็บเรียก, ลากไฟล์, บันทึกไฟล์ |
| [`src-tauri/capabilities/web.json`](src-tauri/capabilities/web.json) | สิทธิ์ของหน้าเว็บ PubPab เรียกได้แค่คำสั่งของแอปนี้ |
| [`web/`](web/) | หน้า "กำลังเชื่อมต่อ" ระหว่างรอเน็ต |

ฝั่งหน้าเว็บอยู่ใน repo [pubpab](https://github.com/saycodedevelop/pubpab) ที่ `client/src/lib/native.ts`
หน้าเว็บรู้ว่าเปิดอยู่ในแอปจาก `window.__TAURI_INTERNALS__`

## คำสั่งที่หน้าเว็บเรียกได้

| คำสั่ง | ทำอะไร |
|---|---|
| `pick_files` | หน้าต่างเลือกไฟล์ของ Windows แล้วแชร์ |
| `share_bytes` | แชร์ไฟล์จากหน้าเว็บ (เช่นวางรูปจากคลิปบอร์ด) |
| `read_chunk` | อ่านไฟล์ที่แชร์ทีละก้อน เพื่อส่งผ่าน WebRTC |
| `download_lan` / `download_cancel` | โหลดไฟล์จากแอปอื่นลง `Downloads\PubPab` |
| `save_begin` / `save_chunk` / `save_end` / `save_abort` | บันทึกไฟล์ที่รับผ่าน WebRTC |
| `reveal` | เปิด File Explorer ที่ไฟล์ที่บันทึกไว้ |

event ที่แอปส่งให้หน้าเว็บ: `pubpab:serve` (มีเครื่องอื่นกำลังโหลดไฟล์จากเรา), `pubpab:download` (ความคืบหน้า), `pubpab:drag` และ `pubpab:drop` (ลากไฟล์เข้าหน้าต่าง)

## Build

ต้องมี [Rust](https://rustup.rs) และ Node.js 20 ขึ้นไป บน Windows ต้องมี Visual Studio Build Tools (C++)

```powershell
cd windows
npm ci
cargo test --workspace          # เทส LAN server/ตัวโหลดด้วย socket จริง
npm run build                   # → target\release\bundle\nsis\PubPab_<version>_x64-setup.exe
```

ทดสอบกับห้องแชทที่รันในเครื่อง (`bun run dev:web` ใน repo pubpab):

```powershell
$env:PUBPAB_SERVER = "http://127.0.0.1:8787"; npm run dev
```

ลองแชร์ไฟล์ผ่าน LAN server อย่างเดียว ไม่ต้องเปิดแอป:

```bash
cargo run -p pubpab-lan --example serve -- 40   # ไฟล์ทดสอบ 40 MB แล้วพิมพ์ลิงก์ LAN
```

ทุก push และ PR ที่แก้ `windows/` จะเทสและ build ตัวติดตั้งบน GitHub Actions ([`.github/workflows/windows.yml`](../.github/workflows/windows.yml)) โหลดได้จาก artifacts ของ run นั้น
