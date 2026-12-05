# ส่งแอป Android ขึ้น Google Play และ F-Droid

หลักคือ **ติดตั้งจากไหน อัปเดตจากที่นั่น** แอปมี 3 แบบ (flavor) ที่ใช้โค้ดเดียวกัน ต่างกันแค่ระบบอัปเดต

| flavor | ผู้ใช้ได้แอปจาก | ใครเซ็นแอป | อัปเดตยังไง |
|---|---|---|---|
| `github` | ไฟล์ `.apk` ใน [GitHub Releases](https://github.com/saycodedevelop/pubpab-premium/releases/latest) | กุญแจของเรา (`.signing/pubpab-release.p12`) | แอปโหลดและติดตั้งเวอร์ชันใหม่เอง |
| `play` | Google Play (`.aab`) | Google (กุญแจของเราเป็นแค่ upload key) | Play อัปเดตให้ ในแอปยังขึ้นแถบ "มีเวอร์ชันใหม่" แต่กดแล้วเปิดหน้าอัปเดตของ Play |
| `fdroid` | F-Droid | F-Droid build เองจากโค้ดใน tag | แอป F-Droid อัปเดตให้ ไม่มีโค้ดอัปเดตและไม่มีไลบรารีของ Google |

แอปจากคนละที่เซ็นด้วยกุญแจคนละชุด จึงติดตั้งทับกันไม่ได้ ถ้าผู้ใช้จะย้ายจาก GitHub ไป Play (หรือ F-Droid) ต้องลบแอปเดิมก่อน

แอปคอม (Microsoft Store, Mac App Store) ยังไม่ทำ

## ข้อมูลหน้าร้าน

Google Play และ F-Droid ใช้ข้อมูลชุดเดียวกันใน [`fastlane/metadata/android/`](../fastlane/metadata/android/) แบ่งเป็นโฟลเดอร์ละภาษา (15 ภาษาเหมือนในแอป)

| ไฟล์ | คืออะไร | ยาวได้ไม่เกิน |
|---|---|---|
| `title.txt` | ชื่อแอป | 30 ตัวอักษร |
| `short_description.txt` | คำโปรยบรรทัดเดียว | 80 ตัวอักษร |
| `full_description.txt` | คำอธิบายเต็ม | 4000 ตัวอักษร |
| `changelogs/<versionCode>.txt` | "มีอะไรใหม่" ของเวอร์ชันนั้น (มีเฉพาะ `en-US` กับ `th`) | 500 ตัวอักษร |
| `images/icon.png` | ไอคอน 512×512 (เฉพาะ `en-US`) | |
| `images/featureGraphic.png` | ภาพแบนเนอร์ 1024×500 (`en-US` กับ `th`) | |
| `images/phoneScreenshots/1–4.png` | ภาพหน้าจอ 1080×1920: แชท, แจ้งเตือน, ห้อง, ตั้งค่า (`en-US` กับ `th`) | |

- `node scripts/release.mjs store-notes` เขียน `changelogs/<versionCode>.txt` จากหัวข้อของเวอร์ชันนี้ใน [CHANGELOG.md](../CHANGELOG.md) เอง
  - เก็บเฉพาะข้อที่เกี่ยวกับ Android ข้อที่ขึ้นต้นด้วย Windows / Mac / Linux / แอปคอม ถูกตัดออก
  - ถ้ายาวเกิน 500 ตัวอักษร จะเหลือแค่ข้อหลัก ถ้ายังเกินอีกก็จะ error ให้เขียน CHANGELOG ให้สั้นลง
- `node scripts/release.mjs check` (CI รันทุก PR) ตรวจความยาว ขนาดรูป และว่า "มีอะไรใหม่" ตรงกับ CHANGELOG.md
- ภาษาที่ไม่มีภาพหน้าจอของตัวเอง หน้าร้านจะใช้ภาพของ `en-US`

## Google Play

### 1. สมัครบัญชีนักพัฒนา (ครั้งเดียว)

1. เปิด [Play Console](https://play.google.com/console/signup) ด้วยบัญชี Google ที่จะใช้ดูแลแอป
2. เลือกบัญชีแบบ **ส่วนตัว (Personal)** แล้วจ่ายค่าสมัคร 25 ดอลลาร์ (ครั้งเดียว)
3. ยืนยันตัวตนด้วยบัตรประชาชนหรือพาสปอร์ต และยืนยันเบอร์โทร
4. อีเมลติดต่อที่แสดงบนหน้าร้าน ใช้ `saycode.develop@gmail.com`

บัญชีส่วนตัวที่เพิ่งสมัครต้อง **ให้คนทดสอบอย่างน้อย 12 คน ติดต่อกัน 14 วัน** ก่อนเปิดให้ทุกคนโหลด ([รายละเอียด](https://support.google.com/googleplay/android-developer/answer/14151465))

### 2. สร้างแอป

Play Console → **Create app**

- App name: `PubPab`
- Default language: **English (United States) – en-US** (ภาษาอื่นเพิ่มเป็นคำแปลทีหลัง)
- App or game: App · Free or paid: Free
- ติ๊กยอมรับนโยบายแล้วกด Create app

### 3. หน้าร้าน (Grow users → Store presence → Main store listing)

- คัดลอกข้อความจาก `fastlane/metadata/android/en-US/` ไปวาง และอัปโหลดรูปจาก `en-US/images/`
- กด **Manage translations → Add your own translations** เลือกอีก 14 ภาษา แล้วคัดลอกจากโฟลเดอร์ของแต่ละภาษา ภาษาไทยมีรูปแบนเนอร์กับภาพหน้าจอของตัวเองใน `th/images/`
- Store settings: Category **Tools**, อีเมล `saycode.develop@gmail.com`, เว็บไซต์ `https://pubpab.olilo.online`

### 4. เนื้อหาแอป (Policy and programs → App content)

| หัวข้อ | ตอบ |
|---|---|
| Privacy policy | `https://pubpab.olilo.online/privacy` |
| App access | All functionality is available without special access (ไม่มีการล็อกอิน) |
| Ads | No |
| Content rating | กรอกแบบสอบถาม: ไม่มีความรุนแรง/เนื้อหาผู้ใหญ่, **ผู้ใช้คุยและส่งไฟล์หากันได้ = Yes**, แชร์ตำแหน่ง = No, ซื้อของในแอป = No |
| Target audience | **18 ปีขึ้นไป** (ถ้าเลือกอายุต่ำกว่านี้ จะมีข้อกำหนดเรื่องเด็กเพิ่ม) |
| Advertising ID | No (แอปไม่ใช้) |
| Government / Financial / Health / News | ไม่ใช่ทั้งหมด |
| Data safety | ดูหัวข้อถัดไป |
| Foreground service permissions | ดูหัวข้อถัดไป |

#### Data safety

ตอบตามสิ่งที่แอปทำจริง (ตรงกับ [นโยบายความเป็นส่วนตัว](https://pubpab.olilo.online/privacy))

- Does your app collect or share any of the required user data types? **Yes**
- Is all of the user data collected by your app encrypted in transit? **Yes** (แอปคุยกับ server ผ่าน HTTPS/WSS เท่านั้น)
- Which account creation methods does your app support? **ไม่มีบัญชีผู้ใช้**
- Do you provide a way for users to request that their data is deleted? **No** (ไม่มีบัญชี และระบบลบเองอัตโนมัติ 10 นาทีหลังทุกคนออกจากห้อง)

ข้อมูลที่ต้องติ๊กมี 3 อย่าง ทุกอย่างเป็น **Collected** ไม่ใช่ **Shared**
purpose คือ **App functionality** และ **Fraud prevention, security, and compliance** (ข้อความที่ถูกรายงานเก็บไว้ให้ทีมงานตรวจ 30 วัน)

| Data type | ทำไม | ephemeral? | บังคับ? |
|---|---|---|---|
| Personal info → **Name** | ชื่อที่แสดงในห้อง (สุ่มให้ เปลี่ยนเองได้) server เก็บไปกับข้อความและในรายงาน | No | Required |
| Messages → **Other in-app messages** | ข้อความแชทและชื่อไฟล์ที่ประกาศในห้อง server เก็บ 50 ข้อความล่าสุดของห้อง และสำเนาข้อความที่ถูกรายงาน | No | Required |
| Device or other IDs | รหัสเครื่องแบบสุ่มของแอป (peer id) ติดไปกับข้อความ และใช้ในรายงานกับการบล็อก | No | Required |

ไม่ต้องติ๊ก

- **Files and docs**: ตัวไฟล์ส่งตรงระหว่างเครื่อง ไม่ผ่าน server
- **Location**: ห้องอัตโนมัติใช้ค่า hash ของวงเครือข่าย ไม่ได้ใช้หาตำแหน่ง
- **App activity, Crash logs, Advertising ID**: แอปไม่มีตัวติดตามหรือระบบส่งรายงานแอปค้าง
- ข้อความที่ส่งให้คนอื่นในห้องเป็นสิ่งที่ผู้ใช้ตั้งใจส่งเอง Google ไม่นับเป็น "Shared" และ Cloudflare เป็นผู้ให้บริการ server ก็ไม่นับเช่นกัน
- รายชื่อคนที่บล็อกเก็บในเครื่องอย่างเดียว ไม่นับเป็นข้อมูลที่เก็บ

#### Foreground service (ทำงานเบื้องหลัง)

แอปใช้ foreground service แบบ `remoteMessaging` ([ข้อกำหนด](https://support.google.com/googleplay/android-developer/answer/13392821))
เลือก **Remote messaging** แล้วใส่คำอธิบายนี้

> PubPab keeps the user's chat room connected while the app is closed, so the user receives new messages and files from their other devices and can reply from the notification. The service starts only when background mode is on (it is on by default and can be turned off in Settings or from the notification), shows a persistent notification with the room name and a button to stop, and does nothing else.

แนบลิงก์วิดีโอสั้น ๆ (YouTube แบบ Unlisted หรือ Google Drive ที่ใครมีลิงก์ก็ดูได้) ที่ถ่ายหน้าจอมือถือให้เห็นว่า

1. เปิดแอป เห็นแจ้งเตือนค้าง "PubPab ทำงานอยู่เบื้องหลัง"
2. ปัดปิดแอป แล้วส่งข้อความจากอีกเครื่อง
3. แจ้งเตือนข้อความใหม่เด้งขึ้น และตอบกลับจากแจ้งเตือนได้
4. ปิดทำงานเบื้องหลังในหน้าตั้งค่า แล้วแจ้งเตือนค้างหายไป

### 5. อัปโหลดเวอร์ชันแรก

1. build `.aab` บนเครื่องที่มี `.signing/` (ต้องตั้ง `JAVA_HOME` เป็น JDK 17–21)

   ```bash
   node scripts/release.mjs play ../play-files    # → ../play-files/PubPab-<เวอร์ชัน>-play.aab
   ```

2. Play Console → Test and release → Testing → **Closed testing** → Create track (หรือใช้ track ที่มีอยู่)
3. Countries/regions: เลือกประเทศที่จะเปิด · Testers: สร้างรายชื่ออีเมล Gmail ของคนทดสอบ 12 คนขึ้นไป
4. **Create new release**
   - ถ้า Play ถามเรื่อง app signing ให้เลือก **Use Google-generated key** (ค่าเริ่มต้น) Google จะเก็บกุญแจเซ็นแอปให้ ส่วนกุญแจใน `.signing/` กลายเป็น upload key ถ้าหายก็ขอ Google เปลี่ยนได้
   - อัปโหลดไฟล์ `.aab`
   - Release notes: คัดลอกจาก `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt` และ `th/…` ใส่ในช่องภาษาของมัน
5. Review release → Start rollout to Closed testing แล้วรอ Google ตรวจ (ไม่กี่ชั่วโมงถึงหลายวัน)
6. ส่งลิงก์เข้าร่วมทดสอบ (หน้า track → Testers → Copy link) ให้คนทดสอบ ทุกคนต้องกดเข้าร่วม ติดตั้งจาก Play และอยู่ครบ 14 วัน
7. ครบ 14 วันแล้ว ไปที่ Dashboard → **Apply for production** ตอบคำถามเรื่องการทดสอบ รอ Google อนุมัติ แล้วสร้าง release ใน **Production** ด้วย `.aab` ตัวเดิมหรือใหม่กว่า

อยากลองระบบอัปเดตของ Play เอง: อัปโหลดเวอร์ชันหนึ่งขึ้น **Internal testing** (ไม่ต้องรอตรวจนาน) ติดตั้งจาก Play แล้วอัปโหลดเวอร์ชันที่ใหม่กว่า เปิดแอปจะเห็นแถบ "มีเวอร์ชันใหม่"

### 6. ลงทะเบียนกุญแจของไฟล์ APK บน GitHub (ยืนยันตัวนักพัฒนา)

ตั้งแต่ 30 ก.ย. 2026 Google เริ่มบังคับ [ยืนยันตัวนักพัฒนา](https://developer.android.com/developer-verification) ในไทย บราซิล อินโดนีเซีย และสิงคโปร์
ตอนนี้บังคับเฉพาะแอปที่ติดตั้งจากสโตร์ที่ร่วมโครงการ (Google Play, Samsung, OPPO, vivo, Xiaomi, HONOR) แต่หน้าเอกสารบางส่วนบอกว่าจะครอบคลุมทุกช่องทางในอนาคต (ทั่วโลกปี 2027)

แอปบน Play ลงทะเบียนให้เอง แต่ไฟล์ `.apk` บน GitHub เซ็นด้วยกุญแจอีกชุด จึงควรลงทะเบียนกุญแจนี้ไว้ด้วยใน Play Console ([วิธีทำ](https://developer.android.com/developer-verification/guides/google-play-console)) เพื่อให้ไฟล์จาก GitHub ยังติดตั้งได้เมื่อ Google ขยายกฎ

- ชื่อแพ็กเกจ: `online.olilo.pubpab`
- SHA-256 ของกุญแจ GitHub: `0C:87:E5:2F:EA:D1:F1:B3:49:4B:17:F9:57:30:D9:2C:2E:27:B9:32:F9:01:46:A1:76:3E:C3:8C:9C:6F:03:EF`

### ข้อที่อาจโดนถามตอนตรวจ

- **แชทในแอป** Google นับแชทเป็นเนื้อหาที่ผู้ใช้สร้าง ([นโยบาย UGC](https://support.google.com/googleplay/android-developer/answer/9876937)) ซึ่งขอให้มีปุ่มรายงานเนื้อหา ปุ่มบล็อกผู้ใช้ และข้อตกลงการใช้งาน
  - รายงานและบล็อกมีแล้ว: กดค้างที่ข้อความของคนอื่น (ดูหัวข้อถัดไป)
  - ข้อกำหนดการใช้งานมีแล้วที่ [pubpab.olilo.online/terms](https://pubpab.olilo.online/terms) ก่อนส่งข้อความ ส่งไฟล์ หรือเปลี่ยนชื่อครั้งแรก แอปจะขึ้นหน้าต่าง "ก่อนเริ่มใช้งาน" ให้กด **ยอมรับ** ก่อน
  - ถ้าผู้ตรวจถามว่าจัดการเนื้อหาที่ถูกรายงานอย่างไร: ทีมงานอ่านรายงานทุกวัน (หัวข้อถัดไป) ข้อความในห้องหายเองเมื่อห้องว่าง 10 นาที ตอนนี้ยังไม่มีเครื่องมือลบข้อความหรือแบนคนจากฝั่ง server
- **foreground service แบบ `remoteMessaging`** ถ้า Google ไม่รับ ทางเลือกคือเปลี่ยนเป็น `specialUse` พร้อมเหตุผล

### อ่านรายงานจากผู้ใช้

ผู้ใช้รายงานข้อความได้จากเมนูของข้อความ server เก็บสำเนาข้อความ เหตุผล และชื่อคนส่งกับคนรายงานไว้ 30 วัน
วิธีเปิดอ่านอยู่ใน [README ของ repo pubpab](https://github.com/saycodedevelop/pubpab#รายงานและบล็อก) (ต้องตั้ง secret `REPORTS_TOKEN` ใน Cloudflare ก่อน)
ควรเข้าไปดูเป็นประจำ เพราะนโยบายของ Google ขอให้ผู้พัฒนาจัดการเนื้อหาที่ถูกรายงาน

## F-Droid

F-Droid รับเฉพาะแอปโอเพนซอร์ส และ build แอปเองจากโค้ดใน tag ของ GitHub แล้วเซ็นด้วยกุญแจของ F-Droid
สูตร build อยู่ที่ [`stores/fdroid/online.olilo.pubpab.yml`](fdroid/online.olilo.pubpab.yml)

- build flavor `fdroid` ไม่มีไลบรารีของ Google (CI ตรวจทุก PR ว่าในแอปไม่มีโค้ดของ Google Play / GMS)
  - สูตรยังสั่งลบบรรทัด `playImplementation` ใน `build.gradle.kts` และโฟลเดอร์ `apk/app/src/play` ก่อน build (`prebuild` / `rm`) ตัวสแกนของ F-Droid จะได้ไม่เจอชื่อไลบรารีของ Google
- ติด anti-feature **NonFreeNet** เพราะห้องแชทอยู่บน server ที่โค้ดไม่เปิด ถ้าวันหนึ่งเปิดโค้ด repo `pubpab` ด้วย license โอเพนซอร์ส ให้ลบออก
- ตั้งแต่ 0.7.0 แอปส่งไฟล์ใน Wi-Fi แบบเข้ารหัส (TLS) และไม่เปิด cleartext แล้ว ตัวสแกนของ F-Droid จึงไม่เตือนเรื่อง `usesCleartextTraffic` อีก
- ชื่อแอป คำอธิบาย รูป และ "มีอะไรใหม่" F-Droid อ่านจาก [`fastlane/metadata/android/`](../fastlane/metadata/android/) ใน repo นี้
- F-Droid build แล้วเซ็นด้วยกุญแจของ F-Droid เอง แอปจาก F-Droid จึงติดตั้งทับแอปจาก GitHub หรือ Play ไม่ได้ (และกลับกัน)

**ไฟล์สูตรต้องอยู่ในรูปแบบที่ `fdroid rewritemeta` เขียนพอดี** ไม่งั้น CI ของ fdroiddata ไม่ผ่าน ไฟล์ใน repo นี้จัดรูปแบบไว้แล้ว ใช้ทั้งไฟล์ได้เลย

- ขึ้นบรรทัดแบบ LF และมีบรรทัดว่างท้ายไฟล์ ถ้าพิมพ์หรือวางในหน้าเว็บของ GitLab อาจกลายเป็น CRLF ให้อัปโหลดทั้งไฟล์แทน
- หัวข้อเรียงตามลำดับของ F-Droid และไม่มี comment เพราะ rewritemeta ลบ comment ทิ้ง คำอธิบายจึงอยู่ในหน้านี้แทน
- `commit:` ต้องเป็น hash เต็ม 40 ตัวของ commit ที่ tag ชี้ ไม่ใช่ชื่อ tag (template ของ MR บังคับ) ดูได้จาก `git rev-parse v1.2.3^{commit}`

### ส่งครั้งแรก

F-Droid รับเฉพาะแอปที่เปิดโค้ดและดูแลมาแล้วเกิน 3 เดือน ([Inclusion Policy](https://f-droid.org/docs/Inclusion_Policy/)) repo นี้เปิดเมื่อ 2 ธ.ค. 2026 จึงส่งได้ตั้งแต่ราว **2 มี.ค. 2027**

ครั้งแรกเราส่งไปก่อนที่ [MR !60740](https://gitlab.com/fdroid/fdroiddata/-/merge_requests/60740) build และ CI ผ่านหมดแล้ว แต่ทีม F-Droid ปิด MR ไปเมื่อ 5 ธ.ค. 2026 เพราะยังไม่ครบ 3 เดือน
พอครบแล้วให้ส่งใหม่ โดย fork `saycode.develop/fdroiddata` และ branch `pubpab` มีอยู่แล้ว

1. แก้สูตรใน repo นี้เป็นเวอร์ชันล่าสุดก่อน (ดู [ออกเวอร์ชันใหม่ระหว่างที่ MR ยังไม่ merge](#ออกเวอร์ชันใหม่ระหว่างที่-mr-ยังไม่-merge) ข้อ 1)
2. ใน branch `pubpab` ของ fork เปิด `metadata/online.olilo.pubpab.yml` → **Replace** แล้วเลือกไฟล์สูตร
3. สร้าง **Merge request** ใหม่จาก branch `pubpab` เขียนบอกว่าต่อจาก !60740 แล้วคัดลอกคำอธิบายกับรายการที่ติ๊กไว้จาก MR เดิมมาใช้ได้เลย

ถ้าเริ่มจากศูนย์ (ยังไม่มี fork) ทำตามนี้

1. สมัคร [GitLab](https://gitlab.com/users/sign_up) ถ้า GitLab ขอเบอร์โทรหรือบัตรเพื่อรัน CI ไม่ต้องให้ เขียนบอกใน MR แทนเพื่อให้ทีม F-Droid ช่วยรัน pipeline
2. เปิด [fdroiddata](https://gitlab.com/fdroid/fdroiddata) แล้วกด **Fork**
3. ใน fork ของเรา เข้าโฟลเดอร์ `metadata/` → **+** → **Upload file** เลือก [`stores/fdroid/online.olilo.pubpab.yml`](fdroid/online.olilo.pubpab.yml) แล้ว commit ลง branch ใหม่
4. สร้าง **Merge request** เข้า `fdroid/fdroiddata` ช่องคำอธิบายมี template **Default** ใส่ไว้ให้แล้ว ติ๊กรายการตรวจที่ทำแล้ว และเขียนเหตุผลถ้าข้อไหนยังไม่ได้ทำ (เช่น reproducible builds)
5. CI ของ F-Droid จะลอง build ให้ ทีม F-Droid อาจถามหรือขอแก้ใน MR ตอบในนั้นได้เลย
   - ถ้า CI ไม่ผ่าน ดู log ของ job ได้โดยไม่ต้อง login ที่ `https://gitlab.com/<fork>/-/jobs/<เลข job>/raw`
6. merge แล้ว แอปขึ้น [f-droid.org](https://f-droid.org) ภายในไม่กี่วัน (F-Droid build เป็นรอบ)

ถ้าไม่อยากส่ง MR เอง เปิด [Request For Packaging](https://gitlab.com/fdroid/rfp/-/issues) แทนได้ แต่ต้องรออาสาสมัครมาทำ ซึ่งช้ากว่ามาก
อ่านเพิ่ม: [Quick Start Guide](https://f-droid.org/docs/Submitting_to_F-Droid_Quick_Start_Guide/)

### ออกเวอร์ชันใหม่ระหว่างที่ MR ยังไม่ merge

1. ในไฟล์สูตรของ repo นี้ แก้ `versionName`, `versionCode`, `commit` (hash เต็มของ tag ใหม่), `CurrentVersion` และ `CurrentVersionCode`
2. ใน fork ของ fdroiddata เปิด branch ของ MR → `metadata/online.olilo.pubpab.yml` → **Replace** แล้วเลือกไฟล์ที่แก้
3. รอ pipeline ใน MR ผ่าน

### เวอร์ชันต่อไป (หลังแอปขึ้น F-Droid แล้ว)

ไม่ต้องทำอะไร F-Droid เช็ก tag ใหม่ที่ตรงกับ `v1.2.3` แล้วอ่าน `appVersionCode` กับ `appVersion` ใน `apk/gradle.properties` ของ tag นั้นเอง
(build ตรวจให้ว่าสองค่านี้ตรงกัน และ `release.mjs check` ตรวจตอน PR) จากนั้นตัวจริงของสูตรอยู่ที่ fdroiddata ไฟล์ใน repo นี้เป็นแค่สำเนา

## ออกเวอร์ชันใหม่หลังขึ้นสโตร์แล้ว

1. ใน PR ของเวอร์ชัน: เปลี่ยนเลขเวอร์ชันและ `appVersionCode`, เขียน CHANGELOG.md, รัน `node scripts/release.mjs store-notes` แล้ว `check`
2. ออก release บน GitHub ตามเดิม ([README](../README.md#ออก-release)) → F-Droid เห็น tag ใหม่เอง
3. `node scripts/release.mjs play ../play-files` แล้วอัปโหลด `.aab` ใน Play Console → Production → Create new release ใส่ "มีอะไรใหม่" จาก `changelogs/<versionCode>.txt`
4. Google ตรวจเสร็จเมื่อไหร่ ผู้ใช้ Play จะเห็นแถบ "มีเวอร์ชันใหม่" ในแอป (ข้อความ "มีอะไรใหม่" ในแอปอ่านจาก `latest.json` ของ GitHub เมื่อเลขเวอร์ชันตรงกัน)
