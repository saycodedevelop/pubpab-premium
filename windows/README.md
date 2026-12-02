# PubPab สำหรับ Windows (กำลังทำ)

แผน:

- **Tauri 2** ใช้หน้าจอเดียวกับเว็บ PubPab (React) ที่ build จาก repo [pubpab](https://github.com/saycodedevelop/pubpab)
- ฝั่ง Rust เปิด HTTP server ในวง LAN แบบเดียวกับแอป Android (`/f/<id>?k=<key>`, Range, CORS, Private Network Access) ส่งไฟล์ได้เร็วเต็ม Wi-Fi
- รับไฟล์จากแอปอื่นได้โดยตรง และยังรับไฟล์จากเว็บผ่าน WebRTC ได้เหมือนเดิม เพราะหน้าจอเป็นเว็บ
- build `.msi` และ `.exe` บน GitHub Actions (`windows-latest`) แบบเดียวกับ FREEMIC
