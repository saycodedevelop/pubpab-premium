# Changelog

ทุกเวอร์ชันของแอป PubPab (Android, Windows, macOS, Linux) — ใหม่สุดอยู่บน

แต่ละเวอร์ชันต้องมีทั้ง `### ไทย` และ `### English` เพราะ `scripts/release.mjs` เอาข้อความในนี้ไปใช้ต่อ:
release notes บน GitHub, `latest.json` (หน้าต่าง "มีอะไรใหม่" ตอนแอปเจอเวอร์ชันใหม่) และ CI เช็กว่าเลขเวอร์ชันในแอปมีหัวข้อในไฟล์นี้แล้ว

Every version needs both a `### ไทย` and an `### English` section: `scripts/release.mjs` turns them into the GitHub
release notes and `latest.json` (the "What's new" window the apps show when they find an update).

## 0.7.0 — 2026-12-05

### ไทย

- **ส่งไฟล์ใน Wi-Fi แบบเข้ารหัส** ไฟล์ที่ส่งตรงระหว่างแอป PubPab ใน Wi-Fi เดียวกันถูกเข้ารหัสแล้ว คนอื่นที่ใช้ Wi-Fi เดียวกันแอบดูไฟล์ไม่ได้
  - **Android:** รับไฟล์ทาง Wi-Fi ได้เฉพาะจากแอปเวอร์ชัน 0.7.0 ขึ้นไป ถ้าคนส่งใช้แอปรุ่นเก่า จะขึ้นข้อความให้คนส่งอัปเดตแอปก่อน
  - **Windows / Mac / Linux:** ยังรับไฟล์จากแอปรุ่นเก่าได้เหมือนเดิม แต่ไฟล์นั้นไม่ได้เข้ารหัส
  - คนที่เปิด PubPab ในเว็บเบราว์เซอร์ยังโหลดไฟล์จากแอปได้เหมือนเดิม แต่ไม่ได้เข้ารหัส

### English

- **Encrypted Wi-Fi transfers** — files sent directly between PubPab apps on the same Wi-Fi are now encrypted, so other people on that Wi-Fi can't see them
  - **Android:** receives Wi-Fi files only from apps on version 0.7.0 or newer. If the sender has an older app, you'll see a message asking them to update
  - **Windows / Mac / Linux:** still receives files from older apps as before, but those files aren't encrypted
  - People using PubPab in a web browser can still download files from the apps as before, without encryption

## 0.6.0 — 2026-12-05

### ไทย

- **ข้อกำหนดการใช้งานและนโยบายความเป็นส่วนตัว** ก่อนส่งข้อความหรือไฟล์ครั้งแรก จะขอให้กดยอมรับข้อกำหนดการใช้งานก่อน นโยบายบอกว่า PubPab ใช้ข้อมูลอะไรบ้าง (แทบไม่เก็บอะไรเลย) อ่านทั้งสองหน้าได้จาก "เกี่ยวกับ PubPab"
- **รายงานและบล็อก** รายงานข้อความของคนอื่นให้ทีมงาน PubPab ตรวจ หรือบล็อกคนนั้นเพื่อซ่อนข้อความและแจ้งเตือนจากเขา
  - **Android:** กดค้างที่ข้อความ เลิกบล็อกได้ในหน้าตั้งค่า
  - **Windows / Mac / Linux:** กดปุ่ม ⋯ ข้างข้อความ เลิกบล็อกได้ในรายชื่อคนในห้อง
- **หน้า "เกี่ยวกับ PubPab"** บอกเวอร์ชันของแอป และมีปุ่ม "มีอะไรใหม่" ดูว่าแต่ละเวอร์ชันเปลี่ยนอะไรบ้าง
  - **Windows / Mac / Linux:** บอกเวอร์ชันของหน้าเว็บที่เปิดอยู่ในแอปด้วย
- **Android:** รองรับ Android 16 และเตรียมพร้อมสำหรับ Google Play กับ F-Droid
  - แอปที่ลงจาก Google Play อัปเดตผ่าน Play ส่วนแอปจาก F-Droid ให้แอป F-Droid อัปเดตให้ แอปจาก GitHub อัปเดตตัวเองเหมือนเดิม

### English

- **Terms of use and privacy policy** — you accept the terms of use before your first message or file. The privacy policy explains what PubPab does with your data (it keeps almost nothing). Both are in "About PubPab"
- **Report and block** — report someone's message to the PubPab team, or block them to hide their messages and notifications
  - **Android:** long-press a message. Unblock people in Settings
  - **Windows / Mac / Linux:** use the ⋯ button next to a message. Unblock people in the list of people in the room
- **"About PubPab"** shows the app version, and **What's new** lists the changes in every version
  - **Windows / Mac / Linux:** it also shows the version of the web page inside the app
- **Android:** supports Android 16 and is ready for Google Play and F-Droid
  - The app from Google Play updates through Play, and the app from F-Droid is updated by the F-Droid app. The app from GitHub keeps updating itself as before

## 0.5.0 — 2026-12-04

### ไทย

- **ทำงานเบื้องหลัง** แอปอยู่ในห้องต่อหลังปิดแอป เปิดเองตอนเปิดเครื่อง และเด้งแจ้งเตือนเมื่อมีข้อความหรือไฟล์ใหม่ เปิดไว้ตั้งแต่ติดตั้ง ปิดได้ในหน้า **ตั้งค่า** (ปุ่มเฟืองบนแถบด้านบน)
  - **Android:** ตอบกลับจากแจ้งเตือนได้เลย มีแจ้งเตือนค้างบอกว่าอยู่ห้องไหน มีกี่คน และมีปุ่มปิด ครั้งแรกแอปขออนุญาตแจ้งเตือน (Android 13 ขึ้นไป)
  - **Windows / Mac / Linux:** ปิดหน้าต่างแล้วแอปไปอยู่ที่ไอคอน PubPab ข้างนาฬิกา (Mac: แถบเมนูด้านบน) กดไอคอนหรือแตะแจ้งเตือนเพื่อเปิดกลับ ออกจากแอปจริง ๆ ได้จากเมนูของไอคอน หรือปุ่ม **ออกจาก PubPab** ในหน้าตั้งค่า
  - เน็ตกลับมาหรือเครื่องตื่นจากพัก แอปกลับเข้าห้องเอง แล้วแจ้งข้อความที่พลาดไป (ไม่เกิน 15 นาที)
- **Android:** อัปเดตในแอปเสร็จแล้วมีแจ้งเตือนให้แตะเปิดแอป
- **Linux:** เครื่องที่ไม่มีไอคอนถาดระบบ (libayatana-appindicator) ปิดหน้าต่างแล้วแอปย่อไว้แทน

### English

- **Run in the background** — the apps stay in the room after you close them, start when the device turns on, and notify you about new messages and files. It's on from the start; turn it off in **Settings** (the gear on the top bar)
  - **Android:** reply right from the notification. An ongoing notification shows the room and how many people are in it, with a Turn off button. The app asks for permission to send notifications the first time (Android 13 and newer)
  - **Windows / Mac / Linux:** closing the window moves PubPab to its icon next to the clock (Mac: the menu bar). Click the icon or a notification to bring it back. To quit for real, use the icon's menu or **Quit PubPab** in Settings
  - When the network comes back or the computer wakes up, the apps rejoin the room and tell you about messages you missed (up to 15 minutes)
- **Android:** after an in-app update, a notification lets you reopen the app with one tap
- **Linux:** on desktops without tray icons (libayatana-appindicator), closing the window minimizes PubPab instead

## 0.4.0 — 2026-12-04

### ไทย

- **อัปเดตในแอป** แอปเช็กเวอร์ชันใหม่เอง แล้วขึ้นแถบ "มีเวอร์ชันใหม่" พร้อมหน้าต่างบอกว่ามีอะไรใหม่ตามภาษาที่เลือก
  - **Windows / Mac / Linux:** กดอัปเดต แอปโหลด ติดตั้ง และเปิดใหม่ให้เอง (Linux แบบ .deb/.rpm ถามรหัสผ่านเครื่องก่อนติดตั้ง)
  - **Android:** กดอัปเดต แอปโหลดไฟล์ ตรวจว่าถูกต้อง แล้วติดตั้งให้ เสร็จแล้วแอปปิด ให้เปิดใหม่ (ครั้งแรกต้องอนุญาตให้ PubPab ติดตั้งแอปและกดยืนยัน ครั้งต่อไปบน Android 12 ขึ้นไปไม่ต้องกดยืนยันแล้ว)
  - ตรวจเองได้ที่ปุ่ม **ตรวจหาอัปเดต** ในหน้า "เกี่ยวกับ PubPab"
- ไฟล์อัปเดตทุกไฟล์มีลายเซ็น แอปไม่ติดตั้งไฟล์ที่ลายเซ็นไม่ตรง
- แอปเวอร์ชัน 0.3.0 หรือเก่ากว่ายังอัปเดตเองไม่ได้ ให้โหลดเวอร์ชันนี้ไปติดตั้งทับครั้งเดียว ครั้งต่อไปแอปอัปเดตเองได้

### English

- **In-app updates** — the apps check for new versions and show a "new version" bar with what's new, in your language
  - **Windows / Mac / Linux:** tap Update and the app downloads, installs and restarts itself (Linux .deb/.rpm asks for your password first)
  - **Android:** tap Update — the app downloads the file, verifies it and installs it, then closes so you can reopen it (the first time, allow PubPab to install apps and confirm; after that, Android 12 and newer won't ask again)
  - Check any time with **Check for updates** in "About PubPab"
- Every update file is signed, and the apps refuse files whose signature doesn't match
- Apps on 0.3.0 or older can't update themselves yet: install this version over them once, and later versions arrive in the app

## 0.3.0 — 2026-12-04

### ไทย

- **หน้า "เกี่ยวกับ PubPab"** บอกผู้พัฒนา (Saycode Development) และช่องทางติดต่อ saycode.develop@gmail.com
  - **Android:** แตะโลโก้บนแถบด้านบน ในหน้านี้มีเลขเวอร์ชันของแอปด้วย
  - **Windows / Mac / Linux:** กดโลโก้มุมบนซ้าย หรือกดลิงก์ "เกี่ยวกับ PubPab" ท้ายรายชื่อเครื่อง
- ตัวติดตั้ง Windows แสดงผู้เผยแพร่เป็น Saycode Development

### English

- **"About PubPab" page** with the developer (Saycode Development) and the contact address saycode.develop@gmail.com
  - **Android:** tap the logo on the top bar — the page also shows the app version
  - **Windows / Mac / Linux:** click the logo at the top left, or "About PubPab" below the device list
- The Windows installer shows Saycode Development as the publisher

## 0.2.0 — 2026-12-04

### ไทย

- **15 ภาษา** ไทย, English, 简体中文, 繁體中文, 日本語, 한국어, Tiếng Việt, Bahasa Indonesia, Español, Français, Deutsch, Português, Русский, हिन्दी, العربية
  - แอปเลือกภาษาตามเครื่องให้เอง
  - แอปคอมเปลี่ยนภาษาได้จากปุ่มภาษาบนแถบด้านบน เหมือนเว็บ
  - Android 13 ขึ้นไปเลือกภาษาของแอปแยกจากเครื่องได้ที่ ตั้งค่า → แอป → PubPab → ภาษา
  - ภาษาอาหรับแสดงจากขวาไปซ้าย
- **แอปคอม** ข้อความแจ้งข้อผิดพลาดแสดงตามภาษาที่เลือก
- **ทุกระบบอยู่ใน release เดียว** ไม่ต้องหาแยกตามระบบแล้ว

### English

- **15 languages:** ไทย, English, 简体中文, 繁體中文, 日本語, 한국어, Tiếng Việt, Bahasa Indonesia, Español, Français, Deutsch, Português, Русский, हिन्दी, العربية
  - The apps follow your device language
  - The desktop apps have a language button on the top bar, like the website
  - On Android 13 and later you can pick the app language in Settings → Apps → PubPab → Language
  - Arabic reads right to left
- **Desktop apps:** error messages follow the chosen language
- **Every platform in one release** — no more separate downloads per system

## 0.1.0 — 2026-12-03

### ไทย

- แอปแรกของ PubPab: Android, Windows, macOS (ชิป Apple และ Intel) และ Linux (.deb, .rpm, .AppImage)
- เข้าห้องแชทเดียวกับเว็บ [pubpab.olilo.online](https://pubpab.olilo.online)
- ส่งไฟล์ในวง Wi-Fi/LAN เดียวกันตรงจากเครื่อง เร็วเต็ม Wi-Fi

### English

- The first PubPab apps: Android, Windows, macOS (Apple silicon and Intel) and Linux (.deb, .rpm, .AppImage)
- Join the same chat rooms as the website [pubpab.olilo.online](https://pubpab.olilo.online)
- Send files straight from your device over the same Wi-Fi/LAN, at full Wi-Fi speed
