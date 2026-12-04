package online.olilo.pubpab.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class ReleaseFeedTest {
    private val sha = "0c87e52fead1f1b3494b17f95730d92c2e27b932f90146a1763ec38c9c6f03ef"
    private val url = "https://github.com/saycodedevelop/pubpab-premium/releases/download/v0.4.0/PubPab-0.4.0-android.apk"

    private fun feed(android: String, extra: String = """"notes_i18n": { "th": " ใหม่ ", "en": "New", "ja": "" }""") =
        """{ "version": "0.4.0", "notes": "New", $extra, "android": $android }"""

    private fun android(url: String = this.url, sha: String = this.sha, code: Int = 4000) =
        """{ "version": "0.4.0", "versionCode": $code, "url": "$url", "sha256": "$sha" }"""

    @Test
    fun versionNameFromCode() {
        // แอปจาก Google Play รู้แค่ versionCode ของเวอร์ชันใหม่ — ต้องแปลงกลับเป็นเลขที่คนอ่านได้
        assertEquals("0.6.0", ReleaseFeed.versionName(6000))
        assertEquals("1.2.3", ReleaseFeed.versionName(1_002_003))
        assertEquals("10.0.12", ReleaseFeed.versionName(10_000_012))
    }

    @Test
    fun parsesAndroidRelease() {
        val r = ReleaseFeed.parse(feed(android()))!!
        assertEquals("0.4.0", r.version)
        assertEquals(4000, r.versionCode)
        assertEquals(url, r.url)
        assertEquals(sha, r.sha256)
        // ตัดช่องว่าง และไม่เอาภาษาที่ข้อความว่าง
        assertEquals(mapOf("th" to "ใหม่", "en" to "New"), r.notes)
    }

    @Test
    fun shaIsCaseInsensitive() {
        assertEquals(sha, ReleaseFeed.parse(feed(android(sha = sha.uppercase())))!!.sha256)
    }

    @Test
    fun plainNotesBecomeEnglish() {
        val r = ReleaseFeed.parse("""{ "notes": " Fixes ", "android": ${android()} }""")!!
        assertEquals(mapOf("en" to "Fixes"), r.notes)
    }

    @Test
    fun rejectsBadOrForeignData() {
        assertNull(ReleaseFeed.parse("""{ "version": "0.4.0" }"""))
        assertNull(ReleaseFeed.parse("not json"))
        assertNull(ReleaseFeed.parse(feed("""{ "version": "0.4.0" }""")))
        // ลิงก์ต้องเป็นไฟล์ .apk ใน release ของ repo นี้เท่านั้น
        assertNull(ReleaseFeed.parse(feed(android(url = "https://evil.example/PubPab.apk"))))
        assertNull(ReleaseFeed.parse(feed(android(url = "https://github.com/someone/else/releases/download/v1/PubPab.apk"))))
        assertNull(ReleaseFeed.parse(feed(android(url = url.removeSuffix(".apk") + ".exe"))))
        assertNull(ReleaseFeed.parse(feed(android(sha = "abc"))))
        assertNull(ReleaseFeed.parse(feed(android(code = 0))))
    }

    @Test
    fun testFeedAllowsOnlyItsOwnFolder() {
        val feed = "http://10.0.2.2:8765/latest.json"
        val local = android(url = "http://10.0.2.2:8765/PubPab-0.4.1-android.apk")
        assertEquals("http://10.0.2.2:8765/PubPab-0.4.1-android.apk", ReleaseFeed.parse(feed(local), feed)!!.url)
        assertNull(ReleaseFeed.parse(feed(android(url = "http://10.0.2.2:9999/x.apk")), feed))
        // feed จริงของ GitHub ไม่ยอมไฟล์จากที่อื่น
        assertNull(ReleaseFeed.parse(feed(local)))
    }

    /** latest.json ที่ scripts/release.mjs สร้าง (fixture เดียวกับเทสของสคริปต์และแอปคอม) */
    @Test
    fun parsesLatestJsonFromReleaseScript() {
        val r = ReleaseFeed.parse(File("../../scripts/fixtures/latest.json").readText())!!
        assertEquals("9.8.7", r.version)
        assertEquals(9_008_007, r.versionCode)
        assertEquals("https://github.com/saycodedevelop/pubpab-premium/releases/download/v9.8.7/PubPab-9.8.7-android.apk", r.url)
        assertEquals("ab".repeat(32), r.sha256)
        assertEquals("- **อัปเดต** ในแอป\n  - Android", r.notes["th"])
        assertEquals(setOf("th", "en"), r.notes.keys)
    }

    @Test
    fun picksClosestLanguage() {
        val notes = mapOf("th" to "ไทย", "en" to "English")
        assertEquals("ไทย", ReleaseFeed.pickNotes(notes, "th-TH"))
        assertEquals("English", ReleaseFeed.pickNotes(notes, "ja"))
        assertEquals("繁體", ReleaseFeed.pickNotes(notes + ("zh-TW" to "繁體"), "zh-TW"))
        assertEquals("中文", ReleaseFeed.pickNotes(mapOf("zh" to "中文", "en" to "English"), "zh-CN"))
        // Android รุ่นเก่าเรียกภาษาอินโดนีเซียว่า "in"
        assertEquals("Indonesia", ReleaseFeed.pickNotes(mapOf("id" to "Indonesia", "en" to "English"), "in-ID"))
        assertEquals("ไทย", ReleaseFeed.pickNotes(mapOf("th" to "ไทย"), "de"))
        assertEquals("", ReleaseFeed.pickNotes(emptyMap(), "de"))
    }

    @Test
    fun noteLinesStripMarkdownAndKeepNesting() {
        val text = "- **About page** with the developer\r\n  - **Android:** tap the logo\n    - deep `x`\n\nPlain line\n* star [site](https://x.test/a)"
        assertEquals(
            listOf(
                NoteLine("About page with the developer", 1),
                NoteLine("Android: tap the logo", 2),
                NoteLine("deep x", 3),
                NoteLine("Plain line", 0),
                NoteLine("star site", 1),
            ),
            ReleaseFeed.noteLines(text),
        )
        assertEquals(emptyList<NoteLine>(), ReleaseFeed.noteLines(""))
    }
}
