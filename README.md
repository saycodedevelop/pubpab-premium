# PubPab Premium (ปุ๊บปั๊บ แอป)

แอปของ [PubPab](https://pubpab.olilo.online) สำหรับส่งไฟล์ในวง Wi-Fi ด้วยความเร็วเต็มที่

หน้าเว็บ PubPab ส่งไฟล์ผ่าน WebRTC ซึ่ง browser จำกัดความเร็วไว้ที่ราว 1–2 MB/s แม้จะอยู่ Wi-Fi เดียวกัน
แอปในนี้เปิดให้เครื่องอื่นโหลดไฟล์ตรงในวง LAN (แอปกับแอปเข้ารหัสด้วย TLS) จึงได้ความเร็วเต็ม Wi-Fi
แอปยังเข้าห้องแชทเดียวกับหน้าเว็บ คุยกับคนที่ใช้เว็บได้ตามปกติ

| โฟลเดอร์ | แพลตฟอร์ม | เทคโนโลยี | สถานะ |
|---|---|---|---|
| [`apk/`](apk/) | Android 10 ขึ้นไป | Kotlin + Jetpack Compose | v0.7 ใช้งานได้ |
| [`windows/`](windows/) | Windows 10/11 | Tauri 2 (Rust) | v0.7 ใช้งานได้ |
| [`macos/`](macos/) | macOS 11 ขึ้นไป (Apple Silicon, Intel) | Tauri 2 (Rust) | v0.7 ใช้งานได้ |
| [`linux/`](linux/) | Linux x86_64 (.deb, .rpm, .AppImage) | Tauri 2 (Rust) | v0.7 ใช้งานได้ |
| [`ios/`](ios/) | iPhone / iPad | – | ยังไม่เริ่ม |

**โหลดแอปทุกระบบ (`.apk`, `.exe`, `.dmg`, `.deb`, `.rpm`, `.AppImage`) ได้ที่ [Release ล่าสุด](https://github.com/saycodedevelop/pubpab-premium/releases/latest)** แอปทุกตัวมี 15 ภาษาเหมือนหน้าเว็บ อัปเดตตัวเองเมื่อมีเวอร์ชันใหม่ และทำงานเบื้องหลังได้ คือปิดแอปแล้วยังอยู่ในห้องและเด้งแจ้งเตือนข้อความใหม่ (ดู [CHANGELOG.md](CHANGELOG.md))

โค้ดของแอป Windows, macOS และ Linux อยู่รวมกันใน [`desktop/`](desktop/) ส่วนโฟลเดอร์ `windows/`, `macos/` และ `linux/` เป็นคู่มือติดตั้งของแต่ละระบบ

## ทำงานยังไง

```
มือถือ A (แอป) ──── ห้องแชท wss://pubpab.olilo.online ──── คอม B (เว็บ / แอป)
      │                    (ข้อความ + ประกาศไฟล์)                    │
      └──── https://192.168.x.x:47823/f/<id>?k=<key>&c=<pin> ────────┘
                       ตัวไฟล์วิ่งตรงในวง Wi-Fi ไม่ผ่านเน็ต
```

1. ตอนแชร์ไฟล์ แอปเปิด server เล็ก ๆ ในเครื่อง (port เดียวรับทั้ง HTTPS และ HTTP) แล้วประกาศลิงก์ LAN เข้าห้อง ข้อความ `file-offer` ใช้ `transport: "lan"`
   - ลิงก์ `https://…&c=<pin>` (ตั้งแต่ 0.7.0) เข้ารหัสด้วยใบรับรองที่แอปสร้างเองตอนเปิด `pin` คือ SHA-256 ของใบรับรอง แอปคนรับเชื่อใบรับรองเฉพาะเมื่อตรงกับ pin ที่มากับข้อความในห้อง (wss) คนอื่นใน Wi-Fi เดียวกันจึงแอบดูหรือปลอมเป็นคนส่งไม่ได้
   - ลิงก์ `http://…` ไม่เข้ารหัส ไว้ให้หน้าเว็บ (browser ไม่เชื่อใบรับรองที่เซ็นเอง) และแอปรุ่น 0.6.0 ลงไป
2. ลิงก์แต่ละอันมีกุญแจสุ่ม 24 ตัวอักษร ใครไม่มีลิงก์ก็โหลดไม่ได้ server ของห้องยอมรับเฉพาะ IP ในวง LAN คือ 10/8, 172.16/12 และ 192.168/16
3. ผู้รับโหลดตรงจากเครื่องคนส่ง ได้หลายแบบ
   - **แอป → แอป**: โหลดตรงผ่าน https ที่เข้ารหัส แอป Android 0.7.0 ขึ้นไปไม่โหลดลิงก์ http (ขึ้นข้อความให้คนส่งอัปเดตแอป) ส่วนแอปคอมยังโหลดจากแอปรุ่นเก่าผ่าน http ได้
   - **แอป → เว็บ (Chrome/Edge)**: ใช้ลิงก์ http (ไม่เข้ารหัส) หน้าเว็บใช้ `fetch(url, { targetAddressSpace: "local" })` ของ [Local Network Access](https://developer.chrome.com/blog/local-network-access) browser จะถามผู้ใช้ "อนุญาตให้เข้าถึงอุปกรณ์ในเครือข่าย" หนึ่งครั้ง
   - **เว็บ → แอป Windows/macOS**: แอปเปิดหน้าเว็บอยู่ข้างใน จึงรับผ่าน WebRTC ได้เหมือนเว็บ แล้วบันทึกลงโฟลเดอร์ `Downloads/PubPab`
   - **เว็บ → แอป Android**: ยังไม่รองรับ ในแอปมีปุ่ม "เปิดเว็บ" ให้ไปรับในเบราว์เซอร์แทน
   - **เว็บ → แอป Linux**: ไม่รองรับ เพราะ WebKitGTK ของ Ubuntu/Debian ไม่มี WebRTC การ์ดไฟล์มีปุ่ม "เปิดในเบราว์เซอร์" ให้ไปรับในเบราว์เซอร์แทน แอป Linux จึงส่งไฟล์เป็น `transport: "lan"` เหมือนแอป Android

ข้อความในห้องเป็นรูปแบบเดียวกับ `shared/protocol.ts` และ `shared/lan.ts` ใน repo [pubpab](https://github.com/saycodedevelop/pubpab)

## Build แอป Android

ต้องมี JDK 17–21 (Gradle 8.11 ยังไม่รองรับ JDK 25) และ Android SDK platform 36

```bash
cd apk
./gradlew :app:assembleGithubDebug        # → app/build/outputs/apk/github/debug/app-github-debug.apk
./gradlew :app:testGithubDebugUnitTest    # เทสบน JVM รวม HTTP server จริง
```

แอป Android มี 3 แบบ (product flavor) ที่โค้ดเหมือนกันทุกอย่าง ยกเว้นเรื่องอัปเดต (ติดตั้งจากไหน อัปเดตจากที่นั่น)

| flavor | ใช้กับ | อัปเดต |
|---|---|---|
| `github` | ไฟล์ `.apk` ใน GitHub Releases | อัปเดตตัวเองในแอป มีสิทธิ์ `REQUEST_INSTALL_PACKAGES` |
| `play` | Google Play (`.aab`) | Play อัปเดตให้ผ่าน [In-app updates](https://developer.android.com/guide/playcore/in-app-updates) ไม่มีโค้ดติดตั้งแอปและไม่ขอสิทธิ์นี้ |
| `fdroid` | F-Droid | แอป F-Droid อัปเดตให้ ไม่มีโค้ดอัปเดตและไม่มีไลบรารีของ Google เลย |

วิธีส่งขึ้น Google Play และ F-Droid อยู่ใน [`stores/README.md`](stores/README.md) ข้อมูลหน้าร้าน 15 ภาษาอยู่ใน [`fastlane/metadata/android/`](fastlane/metadata/android/)

ทดสอบกับห้องแชทจริงที่รันในเครื่อง (`bun run dev:web` ใน repo pubpab):

```bash
PUBPAB_TEST_SERVER=http://127.0.0.1:8787 ./gradlew :app:testGithubDebugUnitTest --tests '*InteropTest*'
```

ถ้าจะใช้ server อื่น ให้ build ด้วย `-PserverUrl=https://...`

ทุก push และ PR จะ build APK บน GitHub Actions ([`.github/workflows/android.yml`](.github/workflows/android.yml)) โหลด APK ได้จาก artifacts ของ run นั้น

## Build แอป Windows, macOS และ Linux

ดู [`desktop/README.md`](desktop/README.md)
ไฟล์ที่ build จาก GitHub Actions อยู่ใน artifacts ของ workflow [Windows](.github/workflows/windows.yml), [macOS](.github/workflows/macos.yml) และ [Linux](.github/workflows/linux.yml)

## อัปเดตอัตโนมัติ

ทุก release มีไฟล์ `latest.json` ที่บอกเวอร์ชันล่าสุด, changelog ไทย/อังกฤษ และไฟล์ของแต่ละระบบ
แอปเปิด `https://github.com/saycodedevelop/pubpab-premium/releases/latest/download/latest.json` ตอนเปิดแอป และทุก 6 ชั่วโมง
เจอเวอร์ชันใหม่จะขึ้นแถบ "มีเวอร์ชันใหม่" ผู้ใช้กดดูว่ามีอะไรใหม่แล้วกดอัปเดตได้ หรือกด "ตรวจหาอัปเดต" ในหน้าเกี่ยวกับ

- **Windows / macOS / Linux**: ใช้ [updater ของ Tauri](https://v2.tauri.app/plugin/updater/) ไฟล์อัปเดตทุกไฟล์เซ็นด้วยกุญแจของ PubPab แอปตรวจลายเซ็นกับกุญแจสาธารณะใน [`tauri.conf.json`](desktop/src-tauri/tauri.conf.json) ก่อนติดตั้ง
  - Windows ใช้ตัวติดตั้ง `.exe`, macOS ใช้ `.app.tar.gz`, Linux ใช้ไฟล์แบบเดียวกับที่ติดตั้งไว้ (`.AppImage`, `.deb` หรือ `.rpm`) โดย `.deb`/`.rpm` ถามรหัสผ่านเครื่องก่อนติดตั้ง
- **Android (flavor `github`)**: โหลด `.apk` แล้วตรวจ SHA-256 ตาม `latest.json` กับชื่อแพ็กเกจและ versionCode ในไฟล์ แล้วติดตั้งผ่าน `PackageInstaller` ซึ่งยอมเฉพาะ APK ที่เซ็นด้วยกุญแจเดียวกับแอปเดิม
  - ครั้งแรกระบบถามให้อนุญาต "ติดตั้งแอปที่ไม่รู้จัก" ให้ PubPab และถามยืนยันการติดตั้ง ครั้งต่อไปใน Android 12 ขึ้นไปอัปเดตได้โดยไม่ต้องถาม
  - ติดตั้งเสร็จแล้วแอปจะปิด ผู้ใช้เปิดใหม่เอง
- **Android (flavor `play`)**: ถาม Play ในเครื่องว่ามีเวอร์ชันใหม่ไหม ขึ้นแถบเดียวกัน กดอัปเดตแล้ว Play โหลดและติดตั้งให้ ส่วนข้อความ "มีอะไรใหม่" อ่านจาก `latest.json` เมื่อเลขเวอร์ชันตรงกับที่ Play มีให้
- **Android (flavor `fdroid`)**: ไม่มีระบบนี้ แอป F-Droid อัปเดตให้

แอปเวอร์ชัน 0.3.0 และก่อนหน้ายังไม่มีระบบนี้ ต้องโหลดเวอร์ชันใหม่เองหนึ่งครั้ง

## ทำงานเบื้องหลังและแจ้งเตือน

ตั้งแต่ 0.5.0 แอปอยู่ในห้องต่อหลังปิดแอป เปิดเองตอนเปิดเครื่อง และเด้งแจ้งเตือนเมื่อมีข้อความหรือไฟล์ใหม่
เปิดไว้เป็นค่าเริ่มต้น ปิดได้ในหน้าตั้งค่า (ปุ่มเฟืองบนแถบด้านบน) ทุกแอปใช้กติกาเดียวกันว่าข้อความไหนควรแจ้ง

- ไม่แจ้งข้อความของเราเอง และไม่แจ้งซ้ำ (จำเวลาของข้อความล่าสุดที่แจ้งแล้วไว้ข้ามการเปิดแอปใหม่)
- เน็ตหลุดแล้วต่อใหม่ / เปิดเครื่องใหม่: แจ้งข้อความที่พลาดไปไม่เกิน 15 นาที สูงสุด 10 ข้อความ
- เปิดแอปครั้งแรกไม่แจ้งข้อความเก่าที่อยู่ในห้องอยู่แล้ว
- ส่ง ping ทุก 25 วินาที ถ้าไม่ได้ pong ภายใน 55 วินาทีถือว่าการเชื่อมต่อตาย (เช่นเครื่องหลับแล้วตื่น) แล้วต่อใหม่เอง

**Android** ([`apk/`](apk/)) ใช้ foreground service แบบ `remoteMessaging` ระบบจึงไม่ปิดแอปและไม่ตัดเน็ตตอนจอดับ (Doze)

- มีแจ้งเตือนค้างบอกห้องกับจำนวนคน พร้อมปุ่มปิดทำงานเบื้องหลัง
- ข้อความใหม่รวมเป็นแชทเดียวต่อห้อง (MessagingStyle) ตอบกลับจากแจ้งเตือนได้
- เปิดเครื่องเสร็จ (`BOOT_COMPLETED`) และหลังแอปอัปเดต (`MY_PACKAGE_REPLACED`) แอปกลับเข้าห้องเอง
- สิทธิ์ที่ใช้
  - `POST_NOTIFICATIONS` (Android 13+ ถามผู้ใช้ตอนเปิดแอปครั้งแรก)
  - `FOREGROUND_SERVICE` และ `FOREGROUND_SERVICE_REMOTE_MESSAGING`
  - `RECEIVE_BOOT_COMPLETED`
  - `WAKE_LOCK` (ให้ CPU ตื่นไม่กี่วินาทีตอนมีข้อความเข้ามาขณะจอดับ)

**Windows / macOS / Linux** ปิดหน้าต่างแล้วแอปไปอยู่ที่ไอคอนในถาดระบบ / แถบเมนู และเปิดพร้อมเครื่องแบบไม่เปิดหน้าต่าง
รายละเอียดอยู่ใน [`desktop/README.md`](desktop/README.md#ทำงานเบื้องหลัง)

## รายงานและบล็อก

ข้อความของคนอื่นรายงานหรือบล็อกได้ (Google Play ขอให้แอปแชทมี)

- **Android**: กดค้างที่ข้อความ → เมนู **คัดลอก / รายงาน / บล็อก** เลิกบล็อกได้ในหน้าตั้งค่า
- **Windows / macOS / Linux**: ใช้หน้าเว็บ จึงได้ปุ่ม **⋯** ข้างข้อความเหมือนเว็บ เลิกบล็อกได้ในรายชื่อคนในห้อง
- **รายงาน** ส่ง `{"t":"report","id":<id ข้อความ>,"reason":…}` ไป server ซึ่งเก็บสำเนาข้อความจากประวัติห้องเองไว้ให้ทีมงานตรวจ 30 วัน
- **บล็อก** มีผลเฉพาะเครื่องนั้น (จำด้วย peer id) ซ่อนข้อความกับไฟล์ของคนนั้น และไม่เด้งแจ้งเตือนจากคนนั้น
- **ข้อกำหนดการใช้งาน** ([pubpab.olilo.online/terms](https://pubpab.olilo.online/terms)) ต้องกดยอมรับก่อนส่งข้อความ ส่งไฟล์ (รวมไฟล์ที่แชร์มาจากแอปอื่น) หรือเปลี่ยนชื่อครั้งแรก
  - ฉบับที่ต้องยอมรับคือ `Terms.VERSION` ใน `apk/app/src/main/java/online/olilo/pubpab/Terms.kt` หน้าเว็บ (แอปบนคอม) ใช้ค่าเดียวกันใน `TERMS_VERSION` (`client/src/lib/terms.ts` ของ repo pubpab)
  - แก้เรื่องสำคัญในข้อกำหนดเมื่อไหร่ ให้เปลี่ยนค่านี้ทั้งสองที่ ทุกคนจะถูกขอให้กดยอมรับใหม่

## ออก release

เครื่องที่ออก release ต้องมี Node 20+, [GitHub CLI](https://cli.github.com/) ที่ล็อกอินแล้ว, JDK 17–21 กับ Android SDK และโฟลเดอร์ `.signing/` ที่มีกุญแจเซ็น
กุญแจอยู่บนเครื่องผู้ออก release เท่านั้น ไม่อยู่ใน repo และไม่อยู่ใน GitHub Secrets

| ไฟล์ใน `.signing/` | ใช้ทำอะไร |
|---|---|
| `pubpab-release.p12` + `password.txt` | เซ็น APK และ `.aab` (บน Google Play เป็น upload key เพราะ Google เซ็นแอปด้วยกุญแจของ Play เอง) |
| `tauri-updater.key` + `tauri-updater-password.txt` | เซ็นไฟล์อัปเดตของแอปคอม |

ถ้ากุญแจหาย แอปที่ติดตั้งไว้จะอัปเดตตัวเองไม่ได้อีก ต้องสำรองโฟลเดอร์นี้ไว้ที่ปลอดภัย

**1. เตรียมเวอร์ชันใน PR**

- เปลี่ยนเลขเวอร์ชัน (แบบ `1.2.3`) ให้ตรงกันใน `apk/gradle.properties` (`appVersion`) และ `desktop/Cargo.toml` (`[workspace.package] version`) แล้วรัน `cargo update --workspace` ใน `desktop/` ให้ `Cargo.lock` ตรงด้วย
- ตั้ง `appVersionCode` ใน `apk/gradle.properties` ให้ตรงกับเวอร์ชัน (major×1,000,000 + minor×1,000 + patch เช่น `1.2.3` → `1002003`) F-Droid อ่านเลขนี้ตรง ๆ
- เพิ่มหัวข้อใหม่ไว้บนสุดของ [CHANGELOG.md](CHANGELOG.md) ทั้งไทยและอังกฤษ ให้เขียนสั้น ๆ ให้ผู้ใช้อ่านรู้เรื่อง ข้อความนี้ไปขึ้นใน
  - หน้าต่าง "มีเวอร์ชันใหม่" ตอนแอปเจออัปเดต
  - ปุ่ม **มีอะไรใหม่** ในหน้า "เกี่ยวกับ PubPab" (ทุกเวอร์ชันที่เคยออก)
    - Android: ฝังไฟล์นี้ไว้ในแอปตอน build จึงเปิดได้แม้ไม่มีเน็ต
    - หน้าเว็บและแอปบนคอม: server ของเว็บโหลดจาก release ล่าสุด และจำไว้ 1 ชั่วโมง

  ```markdown
  ## 1.2.3 — 2026-01-31

  ### ไทย

  - **เรื่องใหม่** อธิบายสั้น ๆ
    - ข้อย่อย

  ### English

  - **New thing** short description
    - sub-item
  ```

- `node scripts/release.mjs store-notes` เขียน "มีอะไรใหม่" ของ Google Play / F-Droid จาก CHANGELOG.md (เฉพาะข้อของ Android ไม่เกิน 500 ตัวอักษร)
- `node scripts/release.mjs check` ตรวจว่าเวอร์ชันตรงกัน, CHANGELOG ถูกรูปแบบ และข้อมูลหน้าร้านครบ (workflow [Release check](.github/workflows/release-check.yml) รันให้ทุก PR)

**2. merge PR เข้า main แล้วรอ CI ของ Windows, macOS และ Linux ผ่าน**

CI ของแอปคอมรันเมื่อ commit แก้ `desktop/` (การเปลี่ยนเลขเวอร์ชันใน `desktop/Cargo.toml` ทำให้รันเสมอ) ถ้า commit ล่าสุดบน main ไม่ได้แก้ `desktop/` ให้ใส่ `--sha <commit>` ตอน `download` เพื่อเลือก commit ที่ CI build ไว้

**3. รวมไฟล์และออก release** (ใช้โฟลเดอร์ว่างนอก repo เช่น `../release-files`)

```bash
node scripts/release.mjs download ../release-files   # ไฟล์ที่ CI build จาก commit ล่าสุดบน main (ตรวจ SHA256SUMS ของ CI)
node scripts/release.mjs apk ../release-files        # build + เซ็น APK flavor github บนเครื่องนี้
node scripts/release.mjs prepare ../release-files    # เซ็นไฟล์อัปเดต, เขียน latest.json, SHA256SUMS.txt, RELEASE_NOTES.md
node scripts/release.mjs publish ../release-files --target <commit ที่ download มา>
```

`publish` สร้าง release `v1.2.3` ที่เป็น Latest พร้อมไฟล์ครบทุกระบบ ได้แก่ `.apk`, `.exe`, `.dmg` 2 ไฟล์, `.app.tar.gz` 2 ไฟล์, `.deb`, `.rpm`, `.AppImage`, `latest.json` และ `SHA256SUMS.txt`
พอ release ขึ้นแล้ว แอปทุกเครื่องจะเห็นเวอร์ชันใหม่ภายใน 6 ชั่วโมง หรือทันทีที่เปิดแอปใหม่

**4. ส่งขึ้นสโตร์**

- Google Play: `node scripts/release.mjs play ../play-files` แล้วอัปโหลด `PubPab-1.2.3-play.aab` ใน Play Console (`.aab` ไม่อยู่ใน GitHub release)
- F-Droid: ไม่ต้องทำอะไร F-Droid เห็น tag `v1.2.3` แล้ว build เอง

รายละเอียดอยู่ใน [`stores/README.md`](stores/README.md#ออกเวอร์ชันใหม่หลังขึ้นสโตร์แล้ว)

## License

[MIT](LICENSE)

## ผู้พัฒนา

พัฒนาโดย **Saycode Development** · ติดต่อ [saycode.develop@gmail.com](mailto:saycode.develop@gmail.com)
