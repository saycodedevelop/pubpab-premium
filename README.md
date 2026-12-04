# PubPab Premium (ปุ๊บปั๊บ แอป)

แอปของ [PubPab](https://pubpab.olilo.online) สำหรับส่งไฟล์ในวง Wi-Fi ด้วยความเร็วเต็มที่

หน้าเว็บ PubPab ส่งไฟล์ผ่าน WebRTC ซึ่ง browser จำกัดความเร็วไว้ที่ราว 1–2 MB/s แม้จะอยู่ Wi-Fi เดียวกัน
แอปในนี้เปิดให้เครื่องอื่นโหลดไฟล์ตรงผ่าน HTTP ในวง LAN จึงได้ความเร็วเต็ม Wi-Fi
แอปยังเข้าห้องแชทเดียวกับหน้าเว็บ คุยกับคนที่ใช้เว็บได้ตามปกติ

| โฟลเดอร์ | แพลตฟอร์ม | เทคโนโลยี | สถานะ |
|---|---|---|---|
| [`apk/`](apk/) | Android 10 ขึ้นไป | Kotlin + Jetpack Compose | v0.3 ใช้งานได้ |
| [`windows/`](windows/) | Windows 10/11 | Tauri 2 (Rust) | v0.3 ใช้งานได้ |
| [`macos/`](macos/) | macOS 11 ขึ้นไป (Apple Silicon, Intel) | Tauri 2 (Rust) | v0.3 ใช้งานได้ |
| [`linux/`](linux/) | Linux x86_64 (.deb, .rpm, .AppImage) | Tauri 2 (Rust) | v0.3 ใช้งานได้ |
| [`ios/`](ios/) | iPhone / iPad | – | ยังไม่เริ่ม |

**โหลดแอปทุกระบบ (`.apk`, `.exe`, `.dmg`, `.deb`, `.rpm`, `.AppImage`) ได้ที่ [Release ล่าสุด](https://github.com/saycodedevelop/pubpab-premium/releases/latest)** แอปทุกตัวมี 15 ภาษาเหมือนหน้าเว็บ

โค้ดของแอป Windows, macOS และ Linux อยู่รวมกันใน [`desktop/`](desktop/) ส่วนโฟลเดอร์ `windows/`, `macos/` และ `linux/` เป็นคู่มือติดตั้งของแต่ละระบบ

## ทำงานยังไง

```
มือถือ A (แอป) ──── ห้องแชท wss://pubpab.olilo.online ──── คอม B (เว็บ / แอป)
      │                    (ข้อความ + ประกาศไฟล์)                    │
      └──────────── http://192.168.x.x:47823/f/<id>?k=<key> ─────────┘
                       ตัวไฟล์วิ่งตรงในวง Wi-Fi ไม่ผ่านเน็ต
```

1. ตอนแชร์ไฟล์ แอปเปิด HTTP server เล็ก ๆ ในเครื่อง แล้วประกาศลิงก์ LAN เข้าห้อง ข้อความ `file-offer` ใช้ `transport: "lan"`
2. ลิงก์แต่ละอันมีกุญแจสุ่ม 24 ตัวอักษร ใครไม่มีลิงก์ก็โหลดไม่ได้ server ของห้องยอมรับเฉพาะ IP ในวง LAN คือ 10/8, 172.16/12 และ 192.168/16
3. ผู้รับโหลดตรงจากเครื่องคนส่ง ได้หลายแบบ
   - **แอป → แอป**: โหลดตรงได้เลย
   - **แอป → เว็บ (Chrome/Edge)**: หน้าเว็บใช้ `fetch(url, { targetAddressSpace: "local" })` ของ [Local Network Access](https://developer.chrome.com/blog/local-network-access) browser จะถามผู้ใช้ "อนุญาตให้เข้าถึงอุปกรณ์ในเครือข่าย" หนึ่งครั้ง
   - **เว็บ → แอป Windows/macOS**: แอปเปิดหน้าเว็บอยู่ข้างใน จึงรับผ่าน WebRTC ได้เหมือนเว็บ แล้วบันทึกลงโฟลเดอร์ `Downloads/PubPab`
   - **เว็บ → แอป Android**: ยังไม่รองรับ ในแอปมีปุ่ม "เปิดเว็บ" ให้ไปรับในเบราว์เซอร์แทน
   - **เว็บ → แอป Linux**: ไม่รองรับ เพราะ WebKitGTK ของ Ubuntu/Debian ไม่มี WebRTC การ์ดไฟล์มีปุ่ม "เปิดในเบราว์เซอร์" ให้ไปรับในเบราว์เซอร์แทน แอป Linux จึงส่งไฟล์เป็น `transport: "lan"` เหมือนแอป Android

ข้อความในห้องเป็นรูปแบบเดียวกับ `shared/protocol.ts` และ `shared/lan.ts` ใน repo [pubpab](https://github.com/saycodedevelop/pubpab)

## Build แอป Android

ต้องมี JDK 17–21 (Gradle 8.11 ยังไม่รองรับ JDK 25) และ Android SDK platform 35

```bash
cd apk
./gradlew :app:assembleDebug        # → app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:testDebugUnitTest    # เทสบน JVM รวม HTTP server จริง
```

ทดสอบกับห้องแชทจริงที่รันในเครื่อง (`bun run dev:web` ใน repo pubpab):

```bash
PUBPAB_TEST_SERVER=http://127.0.0.1:8787 ./gradlew :app:testDebugUnitTest --tests '*InteropTest*'
```

ถ้าจะใช้ server อื่น ให้ build ด้วย `-PserverUrl=https://...`

ทุก push และ PR จะ build APK บน GitHub Actions ([`.github/workflows/android.yml`](.github/workflows/android.yml)) โหลด APK ได้จาก artifacts ของ run นั้น

## Build แอป Windows, macOS และ Linux

ดู [`desktop/README.md`](desktop/README.md)
ไฟล์ที่ build จาก GitHub Actions อยู่ใน artifacts ของ workflow [Windows](.github/workflows/windows.yml), [macOS](.github/workflows/macos.yml) และ [Linux](.github/workflows/linux.yml)

## License

[MIT](LICENSE)

## ผู้พัฒนา

พัฒนาโดย **Saycode Development** · ติดต่อ [saycode.develop@gmail.com](mailto:saycode.develop@gmail.com)
