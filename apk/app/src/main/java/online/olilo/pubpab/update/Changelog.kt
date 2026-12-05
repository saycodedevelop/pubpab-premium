package online.olilo.pubpab.update

import android.content.Context

/** หนึ่งเวอร์ชันใน CHANGELOG.md — [notes] แยกภาษา ("th", "en") แบบ markdown ง่าย ๆ (ใช้กับ ReleaseFeed.noteLines) */
data class ChangelogEntry(val version: String, val date: String?, val notes: Map<String, String>)

/**
 * CHANGELOG.md ที่ฝังในแอป (assets — ดู bundle…Changelog ใน build.gradle.kts) สำหรับหน้า "มีอะไรใหม่" ในหน้าเกี่ยวกับ
 * รูปแบบเดียวกับ parseChangelog ใน scripts/release.mjs: "## 1.2.3 — 2026-01-31" แล้วมี "### ไทย" กับ "### English"
 * ต่างกันตรงที่ไม่ throw — บรรทัดที่ไม่รู้จักข้ามไป (ไฟล์ผิดรูปแบบก็ยังเปิดหน้าได้)
 */
object Changelog {
    const val ASSET = "CHANGELOG.md"

    private val HEAD = Regex("""^## (\d+\.\d+\.\d+)(?:\s+—\s+(\d{4}-\d{2}-\d{2}))?\s*$""")
    private val THAI = Regex("""^### ไทย\s*$""")
    private val ENGLISH = Regex("""^### English\s*$""")

    /** แยกเป็นรายเวอร์ชันตามลำดับในไฟล์ (ใหม่สุดก่อน) */
    fun parse(text: String): List<ChangelogEntry> {
        val entries = mutableListOf<ChangelogEntry>()
        var version: String? = null
        var date: String? = null
        var lang: String? = null
        val notes = mutableMapOf<String, StringBuilder>()

        fun flush() {
            val v = version ?: return
            entries += ChangelogEntry(v, date, notes.mapValues { it.value.toString().trim() }.filterValues { it.isNotEmpty() })
            notes.clear()
        }

        for (line in text.lines()) {
            val head = HEAD.matchEntire(line)
            when {
                head != null -> {
                    flush()
                    version = head.groupValues[1]
                    date = head.groupValues[2].ifEmpty { null }
                    lang = null
                }
                line.startsWith("## ") -> { // หัวข้อเวอร์ชันผิดรูปแบบ — ข้ามทั้งส่วนนั้น
                    flush()
                    version = null
                    lang = null
                }
                version == null -> Unit
                THAI.matches(line) -> lang = "th"
                ENGLISH.matches(line) -> lang = "en"
                line.startsWith("### ") -> lang = null
                else -> lang?.let { notes.getOrPut(it) { StringBuilder() }.append(line).append('\n') }
            }
        }
        flush()
        return entries
    }

    /** อ่านจาก assets — ไม่มีไฟล์/อ่านไม่ได้ = รายการว่าง (หน้าต่างยังเปิดได้) */
    fun load(context: Context): List<ChangelogEntry> =
        runCatching { context.assets.open(ASSET).bufferedReader().use { parse(it.readText()) } }.getOrDefault(emptyList())
}
