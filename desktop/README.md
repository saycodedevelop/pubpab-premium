# PubPab สำหรับคอมพิวเตอร์ (Windows, macOS, Linux)

โค้ดแอป PubPab บน Windows 10/11, macOS 11 ขึ้นไป (Apple Silicon และ Intel) และ Linux ใช้ร่วมกันทั้งหมด สร้างด้วย [Tauri 2](https://tauri.app)
วิธีติดตั้งสำหรับผู้ใช้อยู่ใน [`../windows/`](../windows/), [`../macos/`](../macos/) และ [`../linux/`](../linux/)

หน้าต่างแอปเปิดหน้าเว็บ [pubpab.olilo.online](https://pubpab.olilo.online) ตัวจริง หน้าตาและฟีเจอร์จึงตรงกับเว็บเสมอ
ฝั่ง Rust เพิ่มสิ่งที่ browser ทำไม่ได้ให้

- **แชร์ไฟล์ผ่าน LAN** ลากไฟล์เข้าหน้าต่างหรือกดปุ่มแนบไฟล์ แอปเปิด server ในเครื่อง (port 47823 รับทั้ง HTTPS และ HTTP) แล้วประกาศลิงก์ LAN เข้าห้อง เครื่องอื่นในวง Wi-Fi เดียวกันโหลดได้เร็วเต็ม Wi-Fi
- **รับไฟล์จากแอปอื่น** แอปโหลดลิงก์ LAN เองลงโฟลเดอร์ `Downloads/PubPab`
- **คุยกับคนที่ใช้เว็บได้ครบ** แชทในห้องเดียวกัน และคนใช้เว็บโหลดไฟล์จากแอปผ่าน LAN ได้
- **ทำงานเบื้องหลัง** ปิดหน้าต่างแล้วยังอยู่ในห้อง เปิดเองตอนเปิดเครื่อง และเด้งแจ้งเตือนข้อความใหม่ (ดู[ด้านล่าง](#ทำงานเบื้องหลัง))

## แต่ละระบบต่างกันตรงไหน

| | Windows (WebView2) | macOS (WKWebView) | Linux (WebKitGTK) |
|---|---|---|---|
| ส่งไฟล์ให้แอปอื่น / หน้าเว็บในวง Wi-Fi เดียวกัน | ได้ ผ่าน LAN | ได้ ผ่าน LAN | ได้ ผ่าน LAN |
| ส่งไฟล์ให้คนที่ต่อ LAN ไม่ได้ | ได้ ผ่าน WebRTC (ช้ากว่า) | ได้ ผ่าน WebRTC (ช้ากว่า) | ไม่ได้ |
| รับไฟล์จากแอปอื่น | ได้ ผ่าน LAN | ได้ ผ่าน LAN | ได้ ผ่าน LAN |
| รับไฟล์จากคนที่ใช้หน้าเว็บ | ได้ ผ่าน WebRTC | ได้ ผ่าน WebRTC | ไม่ได้ การ์ดไฟล์มีปุ่ม "เปิดในเบราว์เซอร์" ให้ไปรับในเบราว์เซอร์ |

macOS ต้องขออนุญาตผู้ใช้ก่อนต่อเครื่องในวง LAN (macOS 15 ขึ้นไป) และก่อนเขียนลง Downloads ข้อความที่ขึ้นแปลไว้ทุกภาษาใน [`src-tauri/macos/<ภาษา>.lproj/InfoPlist.strings`](src-tauri/macos/) (ภาษาอังกฤษเป็นค่าตั้งต้นใน [`src-tauri/Info.plist`](src-tauri/Info.plist))
แอป macOS เซ็นแบบ ad-hoc (`signingIdentity: "-"`) เพราะยังไม่มีใบรับรอง Apple Developer ผู้ใช้จึงต้องกด Open Anyway ครั้งแรก

WebKitGTK ของ Ubuntu/Debian build มาโดยไม่มี WebRTC (ตรวจแล้วกับ Ubuntu 24.04, WebKitGTK 2.52)
แอปเปิด setting `enable-webrtc` ไว้เผื่อ distro ที่มี WebRTC
หน้าเว็บดูจาก `RTCPeerConnection` เองว่ามีไหม ถ้าไม่มีจะประกาศไฟล์เป็น `transport: "lan"` (คนรับจะไม่ขอผ่าน WebRTC)
และไม่ให้กดรับไฟล์ที่ไม่มีลิงก์ LAN

## โครงสร้าง

| โฟลเดอร์ | หน้าที่ |
|---|---|
| [`lan/`](lan/) | crate `pubpab-lan`: LAN server (TLS ด้วยใบรับรองที่สร้างเอง + HTTP บน port เดียว, Range, CORS, Private Network Access), ตัวโหลดที่ลองทุกลิงก์พร้อมกันและเช็ก pin ของใบรับรอง, ตรวจลิงก์แบบเดียวกับ `shared/lan.ts` |
| [`src-tauri/`](src-tauri/) | ตัวแอป: หน้าต่าง, คำสั่งที่หน้าเว็บเรียก, ลากไฟล์, บันทึกไฟล์ |
| [`src-tauri/src/background.rs`](src-tauri/src/background.rs) | ทำงานเบื้องหลัง: ไอคอนถาดระบบ, ปิดหน้าต่าง = ซ่อน, เปิดพร้อมเครื่อง, แจ้งเตือน, `settings.json` |
| [`src-tauri/capabilities/web.json`](src-tauri/capabilities/web.json) | สิทธิ์ของหน้าเว็บ PubPab เรียกได้แค่คำสั่งของแอปนี้ |
| [`src-tauri/src/error.rs`](src-tauri/src/error.rs) | error ที่ส่งให้หน้าเว็บเป็น `{ code, detail? }` หน้าเว็บแปล code เป็นภาษาของผู้ใช้ |
| [`src-tauri/tauri.windows.conf.json`](src-tauri/tauri.windows.conf.json) | ตัวติดตั้ง NSIS ของ Windows (ภาษาไทยและอินโดนีเซียอยู่ใน [`src-tauri/windows/`](src-tauri/windows/) เพราะ Tauri ไม่มีให้) |
| [`src-tauri/tauri.macos.conf.json`](src-tauri/tauri.macos.conf.json) | `.app` และ `.dmg` ของ macOS (macOS 11 ขึ้นไป) |
| [`src-tauri/tauri.linux.conf.json`](src-tauri/tauri.linux.conf.json) | แพ็กเกจ `.deb`, `.rpm` และ `.AppImage` ของ Linux |
| [`web/`](web/) | หน้า "กำลังเชื่อมต่อ" ระหว่างรอเน็ต (เลือกภาษาตามเครื่องเอง) |

ฝั่งหน้าเว็บอยู่ใน repo [pubpab](https://github.com/saycodedevelop/pubpab) ที่ `client/src/lib/native.ts`
หน้าเว็บรู้ว่าเปิดอยู่ในแอปจาก `window.__TAURI_INTERNALS__`

## คำสั่งที่หน้าเว็บเรียกได้

| คำสั่ง | ทำอะไร |
|---|---|
| `pick_files` | หน้าต่างเลือกไฟล์ของระบบ แล้วแชร์ |
| `share_bytes` | แชร์ไฟล์จากหน้าเว็บ (เช่นวางรูปจากคลิปบอร์ด) |
| `read_chunk` | อ่านไฟล์ที่แชร์ทีละก้อน เพื่อส่งผ่าน WebRTC |
| `download_lan` / `download_cancel` | โหลดไฟล์จากแอปอื่นลง `Downloads/PubPab` |
| `save_begin` / `save_chunk` / `save_end` / `save_abort` | บันทึกไฟล์ที่รับผ่าน WebRTC |
| `reveal` | เปิดโฟลเดอร์ที่เก็บไฟล์ที่บันทึกไว้ |
| `check_update` / `install_update` | ตรวจ / ติดตั้งเวอร์ชันใหม่ |
| `background_state` / `set_background` | อ่าน / เปลี่ยนค่าทำงานเบื้องหลัง (0.5.0 ขึ้นไป) |
| `notify` | เด้งแจ้งเตือน ถ้าผู้ใช้ไม่ได้ดูหน้าต่างอยู่ (คืน `true` ถ้าเด้ง) |
| `set_labels` | ข้อความบนเมนูของไอคอน + แจ้งเตือนตอนปิดหน้าต่างครั้งแรก ตามภาษาที่เลือกในหน้าเว็บ |
| `quit_app` | ออกจากแอปจริง ๆ (ปุ่มในหน้าตั้งค่า) |

event ที่แอปส่งให้หน้าเว็บ: `pubpab:serve` (มีเครื่องอื่นกำลังโหลดไฟล์จากเรา), `pubpab:download` (ความคืบหน้า), `pubpab:drag` และ `pubpab:drop` (ลากไฟล์เข้าหน้าต่าง), `pubpab:drop-error` (แชร์ไฟล์ที่ลากมาไม่ได้)

ทุกคำสั่งที่ error จะส่ง `{ code, detail? }` เช่น `{ "code": "file-gone" }` ไม่ส่งข้อความภาษาไทยแล้ว
หน้าเว็บแปล code ด้วย key `native` ใน `client/src/locales/*.ts` ของ repo pubpab ถ้าเพิ่ม code ใหม่ต้องเพิ่มข้อความที่นั่นทุกภาษา

## ทำงานเบื้องหลัง

เหมือนแอป Android: เปิดไว้เป็นค่าเริ่มต้น ปิดได้ในหน้าตั้งค่า (ปุ่มเฟืองบนแถบด้านบน มีเฉพาะในแอป 0.5.0 ขึ้นไป)

- **ปิดหน้าต่าง = ซ่อน** หน้าเว็บยังต่อห้องอยู่ เปิดกลับได้จากไอคอน PubPab (ถาดระบบ / แถบเมนู Mac), แตะแจ้งเตือน, กดไอคอนใน Dock หรือเปิดแอปอีกครั้ง
  ออกจากแอปจริง ๆ ได้จากเมนูของไอคอน, ปุ่ม "ออกจาก PubPab" ในหน้าตั้งค่า หรือ Cmd+Q บน Mac
  ปิดหน้าต่างครั้งแรกมีแจ้งเตือนบอกว่าแอปยังทำงานอยู่
- **Linux** ไอคอนถาดระบบต้องใช้ `libayatana-appindicator3` (แพ็กเกจ `.deb`/`.rpm` แนะนำให้ลงไว้, `.AppImage` มีในตัว)
  แอปตรวจก่อนสร้างไอคอน ถ้าไม่มี ปิดหน้าต่างแล้วย่อไว้แทนการซ่อน (GNOME ต้องมี extension AppIndicator ถึงจะเห็นไอคอน)
- **เปิดพร้อมเครื่อง** ใช้ [tauri-plugin-autostart](https://v2.tauri.app/plugin/autostart/) เปิดแอปด้วย `--background` (ไม่เปิดหน้าต่าง)
  - Windows: `HKCU\Software\Microsoft\Windows\CurrentVersion\Run` ชื่อ `PubPab`
  - macOS: `~/Library/LaunchAgents/PubPab.plist`
  - Linux: `~/.config/autostart/PubPab.desktop` (AppImage ใช้ path ของไฟล์ `.AppImage`)
  - แอปลงทะเบียนตอนเปิดครั้งแรกครั้งเดียว หลังจากนั้นแตะเฉพาะตอนผู้ใช้เปลี่ยนค่าในหน้าตั้งค่า
    ถ้าผู้ใช้ปิดใน Task Manager / Login Items เอง แอปจะไม่เปิดกลับให้
  - build แบบ debug ไม่ลงทะเบียน
- **แจ้งเตือน** หน้าเว็บเลือกข้อความที่ควรแจ้ง (ไม่ใช่ของเรา ไม่ซ้ำ ข้อความที่พลาดตอนหลุดไม่เกิน 15 นาที กติกาเดียวกับแอป Android)
  แล้วส่งหัวข้อ + เนื้อความที่แปลแล้วมาที่คำสั่ง `notify` แอปเด้งเฉพาะตอนหน้าต่างไม่ได้อยู่ข้างหน้า (ซ่อน / ย่อ / ใช้แอปอื่นอยู่)
  ใช้ [tauri-plugin-notification](https://v2.tauri.app/plugin/notification/) แตะแจ้งเตือนแล้วหน้าต่างกลับมา
  Windows แสดงแจ้งเตือนในนามแอปที่ติดตั้งแล้วเท่านั้น (ใช้ AppUserModelID ของ shortcut ที่ตัวติดตั้งสร้าง)
- ค่าตั้งค่าอยู่ใน `settings.json` ในโฟลเดอร์ config ของแอป (`%APPDATA%\online.olilo.pubpab`, `~/Library/Application Support/online.olilo.pubpab`, `~/.config/online.olilo.pubpab`)

## ภาษา

หน้าเว็บในแอปเลือกภาษาได้ 15 ภาษาจากปุ่มภาษาบนแถบด้านบน เหมือนเว็บ ส่วนที่เป็นของแอปเองแปลไว้ดังนี้

| ส่วน | ภาษา | ไฟล์ |
|---|---|---|
| หน้า "กำลังเชื่อมต่อ" | 15 ภาษา ตามภาษาเครื่อง | [`web/launcher.js`](web/launcher.js) |
| ข้อความขออนุญาตของ macOS | 15 ภาษา ตามภาษาเครื่อง | [`src-tauri/macos/`](src-tauri/macos/) |
| ตัวติดตั้ง Windows | 14 ภาษา (ไม่มีฮินดี เพราะ NSIS ไม่มีภาษานี้) | [`src-tauri/tauri.windows.conf.json`](src-tauri/tauri.windows.conf.json) |
| เมนูของไอคอน, แจ้งเตือนตอนปิดหน้าต่าง | 15 ภาษา ตามที่เลือกในหน้าเว็บ (ก่อนหน้าเว็บโหลดเป็นอังกฤษ) | key `settings` ใน `client/src/locales/*.ts` ของ repo pubpab |

## Build

ต้องมี [Rust](https://rustup.rs) และ Node.js 20 ขึ้นไป

- **Windows** ต้องมี Visual Studio Build Tools (C++)
- **macOS** ต้องมี Xcode Command Line Tools (`xcode-select --install`)
- **Linux** (Debian/Ubuntu) ต้องลง library ของ Tauri ก่อน:

  ```bash
  sudo apt install build-essential file patchelf libssl-dev libxdo-dev \
    libwebkit2gtk-4.1-dev libayatana-appindicator3-dev librsvg2-dev
  ```

```bash
cd desktop
npm ci
cargo test --workspace          # เทส LAN server/ตัวโหลดด้วย socket จริง และสิทธิ์ของหน้าเว็บ
npm run build                   # Windows → target/release/bundle/nsis/*-setup.exe
                                # macOS   → target/release/bundle/{macos,dmg}/ (ตามชิปของเครื่องที่ build)
                                # Linux   → target/release/bundle/{deb,rpm,appimage}/
```

ทดสอบกับห้องแชทที่รันในเครื่อง (`bun run dev:web` ใน repo pubpab):

```bash
PUBPAB_SERVER=http://127.0.0.1:8787 npm run dev           # Linux / macOS
$env:PUBPAB_SERVER = "http://127.0.0.1:8787"; npm run dev  # Windows PowerShell
```

ลองแชร์ไฟล์ผ่าน LAN server อย่างเดียว ไม่ต้องเปิดแอป:

```bash
cargo run -p pubpab-lan --example serve -- 40   # ไฟล์ทดสอบ 40 MB แล้วพิมพ์ลิงก์ LAN
cargo run -p pubpab-lan --example lan_tool -- serve <ไฟล์>                      # แชร์ไฟล์จริง พิมพ์ลิงก์ https และ http
cargo run -p pubpab-lan --example lan_tool -- fetch <ลิงก์> <id> <ขนาด> <ไฟล์ปลายทาง>  # โหลดแบบเดียวกับแอป (เช็ก pin)
```

ทุก push และ PR ที่แก้ `desktop/` จะเทสและ build บน GitHub Actions แล้วเก็บไฟล์ไว้ใน artifacts ของ run นั้น

- [`.github/workflows/windows.yml`](../.github/workflows/windows.yml) → ตัวติดตั้ง Windows
- [`.github/workflows/macos.yml`](../.github/workflows/macos.yml) → `.dmg` สองตัว build บนเครื่อง Apple Silicon และ Intel แยกกัน
- [`.github/workflows/linux.yml`](../.github/workflows/linux.yml) → `.deb`, `.rpm`, `.AppImage` (build บน Ubuntu 22.04 ให้ใช้กับ distro รุ่นเก่าได้)
