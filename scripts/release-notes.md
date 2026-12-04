แอป PubPab (ปุ๊บปั๊บ) ทุกระบบรวมไว้ที่นี่ ส่งไฟล์ถึงกันในวง Wi-Fi ด้วยความเร็วเต็ม Wi-Fi และแชทในห้องเดียวกับเว็บ [pubpab.olilo.online](https://pubpab.olilo.online)

## เลือกไฟล์ให้ตรงกับเครื่อง

| เครื่อง | ไฟล์ |
|---|---|
| Android 10 ขึ้นไป | `PubPab-{{version}}-android.apk` |
| Windows 10/11 (64 บิต) | `PubPab-{{version}}-windows-setup.exe` |
| Mac ชิป Apple (M1, M2, M3, M4 …) | `PubPab_{{version}}_aarch64.dmg` |
| Mac ชิป Intel | `PubPab_{{version}}_x64.dmg` |
| Ubuntu, Debian, Linux Mint, Pop!_OS | `PubPab_{{version}}_amd64.deb` |
| Fedora, openSUSE, RHEL | `PubPab-{{version}}-1.x86_64.rpm` |
| Linux อื่น ๆ | `PubPab_{{version}}_amd64.AppImage` |

ไฟล์อยู่ในหัวข้อ **Assets** ด้านล่าง ส่วน `.app.tar.gz` และ `latest.json` เป็นไฟล์ที่แอปใช้อัปเดตตัวเอง ไม่ต้องโหลด

## มีอะไรใหม่ใน {{version}}

{{changes_th}}

<details>
<summary>What's new (English)</summary>

{{changes_en}}

</details>

ดูทุกเวอร์ชันได้ที่ [CHANGELOG.md](https://github.com/saycodedevelop/pubpab-premium/blob/main/CHANGELOG.md)

## วิธีติดตั้ง

ถ้าใช้แอปเวอร์ชัน 0.4.0 ขึ้นไปอยู่แล้ว แอปจะบอกเองว่ามีเวอร์ชันใหม่ กดอัปเดตในแอปได้เลย

**Android**
1. โหลด `PubPab-{{version}}-android.apk` บนมือถือแล้วเปิดไฟล์
2. ถ้าเครื่องถาม ให้อนุญาต "ติดตั้งแอปที่ไม่รู้จัก"

ติดตั้งทับเวอร์ชันเดิมได้เลย เพราะเซ็นด้วยกุญแจเดิม

**Windows**
1. เปิด `PubPab-{{version}}-windows-setup.exe`
2. ถ้าขึ้นว่า "Windows protected your PC" ให้กด **More info → Run anyway** (ตัวติดตั้งยังไม่ได้เซ็นชื่อผู้พัฒนา)
3. ครั้งแรกที่ส่งไฟล์ ให้ติ๊ก **Private networks** แล้วกด **Allow**

ดูขั้นตอนเต็มที่ [windows/](https://github.com/saycodedevelop/pubpab-premium/tree/main/windows)

**Mac** (macOS 11 ขึ้นไป)
1. เปิด `.dmg` แล้วลาก **PubPab** ไปไว้ใน **Applications**
2. เปิดครั้งแรก macOS จะไม่ยอมเปิด เพราะแอปยังไม่ผ่านการตรวจของ Apple ให้ไปที่ **System Settings → Privacy & Security** แล้วกด **Open Anyway**
3. macOS ถามขออนุญาตเรื่องเครือข่ายในบ้านและโฟลเดอร์ Downloads ให้กด **Allow**

ดูขั้นตอนเต็มที่ [macos/](https://github.com/saycodedevelop/pubpab-premium/tree/main/macos)

**Linux** (glibc 2.34 ขึ้นไป เช่น Ubuntu 22.04, Debian 12, Fedora 35)
- `.deb`: `sudo apt install ./PubPab_{{version}}_amd64.deb`
- `.rpm`: `sudo dnf install ./PubPab-{{version}}-1.x86_64.rpm`
- `.AppImage`: `chmod +x PubPab_{{version}}_amd64.AppImage` แล้วดับเบิลคลิก (ต้องมี FUSE 2)

ดูขั้นตอนเต็มที่ [linux/](https://github.com/saycodedevelop/pubpab-premium/tree/main/linux)

## ข้อจำกัด

- **แอป Android** ยังรับไฟล์ที่ส่งมาจากหน้าเว็บไม่ได้ ให้กด **เปิดเว็บ** แล้วรับในเบราว์เซอร์
- **แอป Linux** ไม่มี WebRTC จึงส่งและรับไฟล์ได้เฉพาะในวง Wi-Fi/LAN เดียวกัน
- ส่งทั้งโฟลเดอร์ยังไม่ได้
- ระหว่างที่คนอื่นกำลังโหลดไฟล์ อย่าออกจากแอป (ปิดหน้าต่างได้ถ้าเปิดทำงานเบื้องหลังไว้)
- ต้องต่ออินเทอร์เน็ตเพื่อเข้าห้องแชท

## ตรวจสอบไฟล์

ค่า SHA-256 ของทุกไฟล์อยู่ใน `SHA256SUMS.txt` ตรวจด้วย `sha256sum -c SHA256SUMS.txt`

ใบรับรองที่ใช้เซ็น APK (SHA-256): `{{apk_cert}}`

---

พัฒนาโดย **Saycode Development** · ติดต่อ [saycode.develop@gmail.com](mailto:saycode.develop@gmail.com)
