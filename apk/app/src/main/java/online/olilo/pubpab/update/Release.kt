package online.olilo.pubpab.update

import online.olilo.pubpab.UiText
import org.json.JSONException
import org.json.JSONObject

/**
 * เวอร์ชันล่าสุดของแอป Android จาก latest.json ใน release ล่าสุดของ pubpab-premium
 * (ไฟล์เดียวกับที่แอปบนคอมใช้ — scripts/release.mjs สร้างให้ตอนออก release)
 *
 * ```json
 * { "version": "0.4.0", "notes_i18n": { "th": "...", "en": "..." },
 *   "android": { "version": "0.4.0", "versionCode": 4000, "url": "https://github.com/.../PubPab-0.4.0-android.apk", "sha256": "..." } }
 * ```
 */
data class AndroidRelease(
    val version: String,
    val versionCode: Int,
    val url: String,
    val sha256: String,
    /** changelog แยกภาษา เช่น th, en */
    val notes: Map<String, String>,
)

data class NoteLine(val text: String, val depth: Int)

/** สถานะการอัปเดตที่หน้าจอแสดง */
data class UpdateState(
    /** เวอร์ชันใหม่ที่เจอ (null = ล่าสุดแล้ว/ยังไม่ได้ตรวจ) */
    val release: AndroidRelease? = null,
    /** หน้าต่าง "มีอะไรใหม่" เปิดอยู่ */
    val open: Boolean = false,
    /** กด "ไว้ทีหลัง" แล้ว — ซ่อนแถบจนกว่าจะเจอเวอร์ชันที่ใหม่กว่านี้ */
    val dismissed: Boolean = false,
    val checking: Boolean = false,
    /** ผลของปุ่ม "ตรวจหาอัปเดต" ที่ไม่เจอเวอร์ชันใหม่ (ล่าสุดแล้ว / ตรวจไม่ได้) — แสดงใต้ปุ่มในหน้าเกี่ยวกับ */
    val checkResult: UiText? = null,
    val phase: UpdatePhase = UpdatePhase.Idle,
    /** ความคืบหน้าตอนโหลด 0–1 (null = ไม่รู้ขนาด) */
    val progress: Float? = null,
    /** อัปเดตไม่สำเร็จเพราะอะไร — แสดงในหน้าต่าง "มีอะไรใหม่" (snackbar อยู่หลังหน้าต่าง มองไม่เห็น) */
    val error: UiText? = null,
)

enum class UpdatePhase { Idle, Downloading, Installing }

object ReleaseFeed {
    private const val REPO = "https://github.com/saycodedevelop/pubpab-premium"
    const val LATEST_JSON = "$REPO/releases/latest/download/latest.json"
    const val RELEASES_PAGE = "$REPO/releases/latest"

    /** โหลดไฟล์ได้เฉพาะจาก release ของ repo นี้ (กันกรณี latest.json ถูกแก้ให้ชี้ไปที่อื่น) */
    private const val DOWNLOAD_PREFIX = "$REPO/releases/download/"
    private val SHA256 = Regex("^[0-9a-f]{64}$")

    /** ที่ที่โหลด APK ได้ — latest.json ของ GitHub: เฉพาะ release ของ repo นี้, feed ทดสอบ: โฟลเดอร์เดียวกับ feed */
    fun downloadPrefix(feed: String): String = if (feed == LATEST_JSON) DOWNLOAD_PREFIX else feed.substringBeforeLast('/') + "/"

    /** versionCode → เลขเวอร์ชัน (กลับด้านของ major·1,000,000 + minor·1,000 + patch ใน build.gradle.kts) เช่น 6000 → "0.6.0" */
    fun versionName(code: Int): String = "${code / 1_000_000}.${code / 1000 % 1000}.${code % 1000}"

    /** null = ไฟล์ไม่มีส่วนของ Android หรือข้อมูลไม่ครบ/ไม่ถูกต้อง */
    fun parse(json: String, feed: String = LATEST_JSON): AndroidRelease? = try {
        val root = JSONObject(json)
        val android = root.optJSONObject("android")
        android?.let {
            val version = it.getString("version")
            val code = it.getInt("versionCode")
            val url = it.getString("url")
            val sha = it.getString("sha256").lowercase()
            if (code <= 0 || !url.startsWith(downloadPrefix(feed)) || !url.endsWith(".apk") || !SHA256.matches(sha)) {
                null
            } else {
                AndroidRelease(version, code, url, sha, notesOf(root))
            }
        }
    } catch (_: JSONException) {
        null
    }

    private fun notesOf(root: JSONObject): Map<String, String> {
        val map = root.optJSONObject("notes_i18n")
        val notes = buildMap {
            map?.keys()?.forEach { lang -> map.optString(lang).trim().takeIf { it.isNotEmpty() }?.let { put(lang, it) } }
        }
        if (notes.isNotEmpty()) return notes
        val plain = root.optString("notes").trim()
        return if (plain.isEmpty()) emptyMap() else mapOf("en" to plain)
    }

    /**
     * changelog ภาษาที่ตรงที่สุด: ภาษาของแอป (เช่น zh-TW) → ภาษาหลัก (zh) → อังกฤษ → ไทย → อะไรก็ได้
     * [languageTag] แบบ BCP 47 เช่น "th", "zh-TW", "pt-BR" ("in" = อินโดนีเซียแบบเก่าของ Android)
     */
    fun pickNotes(notes: Map<String, String>, languageTag: String): String {
        val tag = languageTag.replace('_', '-')
        val base = tag.substringBefore('-').let { if (it == "in") "id" else it }
        return notes[tag] ?: notes[base] ?: notes["en"] ?: notes["th"] ?: notes.values.firstOrNull().orEmpty()
    }

    /** changelog (markdown ง่าย ๆ: "- ข้อ", "  - ข้อย่อย", **ตัวหนา**, `โค้ด`, [ลิงก์](url)) → บรรทัดสำหรับแสดง */
    fun noteLines(text: String): List<NoteLine> = text.lines().filter { it.isNotBlank() }.map { raw ->
        val bullet = BULLET.matchEntire(raw)
        val body = (bullet?.groupValues?.get(2) ?: raw.trim())
            .replace(BOLD, "$1")
            .replace(CODE, "$1")
            .replace(LINK, "$1")
            .trim()
        NoteLine(body, if (bullet != null) bullet.groupValues[1].length / 2 + 1 else 0)
    }

    private val BULLET = Regex("""^(\s*)[-*]\s+(.*)$""")
    private val BOLD = Regex("""\*\*(.+?)\*\*""")
    private val CODE = Regex("""`([^`]+)`""")
    private val LINK = Regex("""\[([^\]]+)]\([^)]*\)""")
}
