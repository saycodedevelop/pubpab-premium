package online.olilo.pubpab.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ChangelogTest {
    private val sample = """
        # Changelog

        คำอธิบายก่อนเวอร์ชันแรก — ไม่ใช่ส่วนของเวอร์ชันไหน

        ## 0.2.0 — 2026-12-04

        ### ไทย

        - **ใหม่** ข้อแรก
          - ข้อย่อย

        ### English

        - **New** first

        ## 0.1.0

        ### English

        - Only English

        ### Notes

        - not a language section, skipped
    """.trimIndent()

    @Test
    fun parsesVersionsNewestFirst() {
        val entries = Changelog.parse(sample)
        assertEquals(listOf("0.2.0", "0.1.0"), entries.map { it.version })
        assertEquals("2026-12-04", entries[0].date)
        assertNull(entries[1].date)
        assertEquals("- **ใหม่** ข้อแรก\n  - ข้อย่อย", entries[0].notes["th"])
        assertEquals("- **New** first", entries[0].notes["en"])
        assertEquals(mapOf("en" to "- Only English"), entries[1].notes)
    }

    @Test
    fun skipsBadHeadingsInsteadOfFailing() {
        val text = "## 0.3.0 — 2026-12-05\n### English\n- ok\n## not a version\n### English\n- lost\n## 0.2.0\n### ไทย\n- ไทย\r\n"
        val entries = Changelog.parse(text)
        assertEquals(listOf("0.3.0", "0.2.0"), entries.map { it.version })
        assertEquals("- ok", entries[0].notes["en"])
        assertEquals(mapOf("th" to "- ไทย"), entries[1].notes)
        assertTrue(Changelog.parse("").isEmpty())
    }

    @Test
    fun realChangelogHasThisVersionInBothLanguages() {
        // ไฟล์เดียวกับที่ build.gradle.kts ฝังในแอป — เวอร์ชันบนสุดต้องเป็นเวอร์ชันของแอป และมีทั้งไทยและอังกฤษ
        val version = File("../gradle.properties").readLines().first { it.startsWith("appVersion=") }.substringAfter('=').trim()
        val entries = Changelog.parse(File("../../CHANGELOG.md").readText())
        assertEquals(version, entries.first().version)
        for (entry in entries) {
            assertTrue("${entry.version} ไม่มีภาษาไทย", !entry.notes["th"].isNullOrBlank())
            assertTrue("${entry.version} ไม่มีภาษาอังกฤษ", !entry.notes["en"].isNullOrBlank())
        }
    }
}
