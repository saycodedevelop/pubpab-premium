# PubPab สำหรับ Linux

แอป PubPab (ปุ๊บปั๊บ) บน Linux แบบ 64 บิต (x86_64) แชทในห้องเดียวกับเว็บ [pubpab.olilo.online](https://pubpab.olilo.online)
และส่งไฟล์ถึงกันในวง Wi-Fi ด้วยความเร็วเต็ม Wi-Fi

โค้ดใช้ร่วมกับแอป Windows อยู่ที่ [`../desktop/`](../desktop/)

## ติดตั้ง

โหลดไฟล์ที่ตรงกับเครื่องจากหน้า [Release ล่าสุด](https://github.com/saycodedevelop/pubpab-premium/releases/latest)

| เครื่อง | ไฟล์ | คำสั่งติดตั้ง |
|---|---|---|
| Ubuntu, Debian, Linux Mint, Pop!_OS | `.deb` | `sudo apt install ./PubPab_<เวอร์ชัน>_amd64.deb` |
| Fedora, openSUSE, RHEL | `.rpm` | `sudo dnf install ./PubPab-<เวอร์ชัน>-1.x86_64.rpm` |
| distro อื่น | `.AppImage` | `chmod +x PubPab_<เวอร์ชัน>_amd64.AppImage` แล้วดับเบิลคลิก |

AppImage ต้องมี FUSE 2 ถ้าเปิดไม่ขึ้นบน Ubuntu ให้ลง `libfuse2t64` (Ubuntu 24.04 ขึ้นไป) หรือ `libfuse2` (รุ่นก่อนหน้า)

## ทำอะไรได้

- หน้าตาและการใช้งานเหมือนเว็บ PubPab เพราะแอปเปิดหน้าเว็บตัวจริงอยู่ข้างใน
- ส่งไฟล์ได้ 3 ทาง: ลากไฟล์มาวางในหน้าต่าง, กดปุ่มแนบไฟล์ หรือวางรูปจากคลิปบอร์ด
- เครื่องอื่นใน Wi-Fi เดียวกันโหลดไฟล์จากแอปได้ตรง ๆ เร็วเต็ม Wi-Fi ทั้งแอป PubPab บน Android/Windows และหน้าเว็บบน Chrome หรือ Edge
- รับไฟล์จากแอป PubPab เครื่องอื่นได้ ไฟล์จะอยู่ในโฟลเดอร์ **Downloads/PubPab** (โฟลเดอร์ดาวน์โหลดของระบบ) กดปุ่มรูปโฟลเดอร์ที่การ์ดไฟล์เพื่อเปิดดู
- **ทำงานเบื้องหลัง** (เปิดไว้ตั้งแต่ติดตั้ง ปิดได้ที่ปุ่มเฟือง → ตั้งค่า)
  - กดปิดหน้าต่างแล้ว PubPab ยังอยู่ในห้อง ไอคอนอยู่ที่ถาดระบบ คลิกไอคอนแล้วเลือก **เปิด PubPab** หรือ **ออกจาก PubPab**
  - ไอคอนถาดระบบต้องมี `libayatana-appindicator3` (Ubuntu มีอยู่แล้ว) GNOME บน Fedora/Debian ต้องลง extension **AppIndicator and KStatusNotifierItem Support** ถึงจะเห็นไอคอน
    ถ้าเครื่องไม่มี libayatana-appindicator ปิดหน้าต่างแล้วแอปจะย่อไว้แทน
  - เปิดแอปซ้ำจากเมนูแอปก็ได้หน้าต่างเดิมกลับมา
  - มีข้อความใหม่ตอนไม่ได้ดูหน้าต่าง แอปจะเด้งแจ้งเตือน คลิกแจ้งเตือนเพื่อเปิดแอป
  - เปิดเองตอนเปิดเครื่อง (`~/.config/autostart/PubPab.desktop`)

## ข้อจำกัด

แอปบน Linux ใช้ WebKitGTK ของเครื่อง ซึ่ง Ubuntu/Debian build มาโดยไม่มี WebRTC
แอป Linux จึงส่งและรับไฟล์ได้**เฉพาะผ่าน Wi-Fi/LAN เดียวกัน**

- **รับไฟล์จากคนที่ใช้หน้าเว็บไม่ได้** การ์ดไฟล์จะมีปุ่ม "เปิดในเบราว์เซอร์" กดแล้วไปรับใน Firefox/Chrome ของเครื่องแทน
- คนที่อยู่คนละเครือข่ายรับไฟล์จากแอปไม่ได้ (แอป Windows ยังส่งผ่านเน็ตให้ได้ แต่แอป Linux ไม่ได้)
- ส่งทั้งโฟลเดอร์ยังไม่ได้ ให้เลือกไฟล์ข้างในแทน
- ระหว่างที่คนอื่นกำลังโหลดไฟล์ อย่าออกจากแอป (ปิดหน้าต่างได้ถ้าเปิดทำงานเบื้องหลังไว้)
- ต้องต่ออินเทอร์เน็ตเพื่อเข้าห้องแชท

## Firewall

เครื่องอื่นโหลดไฟล์จากแอปผ่าน TCP port **47823** ถ้าเปิด firewall ไว้ต้องอนุญาต port นี้

```bash
# Ubuntu / Debian ที่เปิด ufw (ค่าเริ่มต้นของ Ubuntu ปิด ufw อยู่)
sudo ufw allow 47823/tcp

# Fedora / RHEL (Fedora Workstation เปิด port 1025–65535 ไว้แล้ว ส่วนมากไม่ต้องทำ)
sudo firewall-cmd --permanent --add-port=47823/tcp && sudo firewall-cmd --reload
```

## ถอนการติดตั้ง

```bash
sudo apt remove pub-pab    # .deb
sudo dnf remove pub-pab    # .rpm
```

AppImage ลบไฟล์ทิ้งได้เลย
ถ้าเคยเปิดทำงานเบื้องหลังไว้ ให้ลบ `~/.config/autostart/PubPab.desktop` ด้วย (หรือปิดทำงานเบื้องหลังในแอปก่อนถอน)
