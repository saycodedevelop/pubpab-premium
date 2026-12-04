package online.olilo.pubpab

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * ทุกภาษาใน res/values-xx ต้องมีข้อความครบ, ใช้ %1$s/%1$d ชุดเดียวกับภาษาอังกฤษ, รูปพหูพจน์ครบตามภาษา
 * และอยู่ในรายการภาษาของแอป (xml/locales_config) — อ่านไฟล์ xml ตรง ๆ ไม่ต้องใช้ Android
 */
class StringsTest {
    private val res = File("src/main/res")

    private class Texts(val strings: Map<String, String>, val plurals: Map<String, Map<String, String>>)

    private fun load(folder: String): Texts {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(res, "$folder/strings.xml"))
        val root = doc.documentElement
        val strings = root.children("string").associate { it.getAttribute("name") to it.textContent }
        val plurals = root.children("plurals").associate { p ->
            p.getAttribute("name") to p.children("item").associate { it.getAttribute("quantity") to it.textContent }
        }
        return Texts(strings, plurals)
    }

    private fun Element.children(tag: String): List<Element> {
        val nodes = getElementsByTagName(tag)
        return (0 until nodes.length).map { nodes.item(it) as Element }.filter { it.parentNode == this }
    }

    private fun placeholders(text: String): Set<String> = PLACEHOLDER.findAll(text).map { it.value }.toSet()

    /** % ที่ไม่ใช่ %1$s/%1$d หรือ %% (Android จะ format พัง) */
    private fun strayPercent(text: String) = text.replace(PLACEHOLDER, "").replace("%%", "").contains('%')

    @Test
    fun everyLanguageHasEveryText() {
        val folders = res.listFiles()!!.filter { File(it, "strings.xml").exists() }.map { it.name }.toSet()
        assertEquals(LANGUAGES.keys + "values", folders)
        val base = load("values")
        for (folder in LANGUAGES.keys) {
            val t = load(folder)
            assertEquals("$folder: strings", base.strings.keys, t.strings.keys)
            assertEquals("$folder: plurals", base.plurals.keys, t.plurals.keys)
        }
    }

    @Test
    fun placeholdersMatchEnglish() {
        val base = load("values")
        for (folder in LANGUAGES.keys + "values") {
            val t = load(folder)
            for ((name, text) in t.strings) {
                assertEquals("$folder/$name: \"$text\"", placeholders(base.strings.getValue(name)), placeholders(text))
                assertTrue("$folder/$name: % ที่ไม่มีตำแหน่ง", !strayPercent(text))
                assertTrue("$folder/$name: ว่าง", text.isNotBlank())
            }
            for ((name, items) in t.plurals) {
                val expected = base.plurals.getValue(name).values.flatMap(::placeholders).toSet()
                // other ต้องมีตัวเลขเสมอ, zero/one/two บางภาษาเขียนเป็นคำได้ (เช่น อาหรับ "جهاز واحد")
                assertEquals("$folder/$name other", expected, placeholders(items.getValue("other")))
                for ((quantity, text) in items) {
                    assertTrue("$folder/$name $quantity: \"$text\"", expected.containsAll(placeholders(text)))
                    assertTrue("$folder/$name $quantity: % ที่ไม่มีตำแหน่ง", !strayPercent(text))
                }
            }
        }
    }

    /** รูปพหูพจน์ที่ภาษานั้นมีจริง (ตามกฎ CLDR ที่ Android lint ใช้) */
    @Test
    fun pluralQuantitiesPerLanguage() {
        for ((folder, quantities) in PLURAL_QUANTITIES) {
            for ((name, items) in load(folder).plurals) assertEquals("$folder/$name", quantities, items.keys)
        }
        assertEquals(LANGUAGES.keys + "values", PLURAL_QUANTITIES.keys)
    }

    @Test
    fun appName() {
        assertEquals("PubPab", load("values").strings["app_name"])
        assertEquals("ปุ๊บปั๊บ", load("values-th").strings["app_name"])
        for (folder in LANGUAGES.keys - "values-th") assertEquals(folder, "PubPab", load(folder).strings["app_name"])
    }

    /** Android 13+ แสดงรายการภาษาใน ตั้งค่า > แอป > ภาษา จากไฟล์นี้ */
    @Test
    fun localeConfigListsEveryLanguage() {
        val doc = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
            .newDocumentBuilder().parse(File(res, "xml/locales_config.xml"))
        val nodes = doc.getElementsByTagName("locale")
        val tags = (0 until nodes.length).map { (nodes.item(it) as Element).getAttributeNS(ANDROID_NS, "name") }
        assertEquals(tags.size, tags.toSet().size)
        assertEquals(LANGUAGES.values.toSet() + "en", tags.toSet())
    }

    private companion object {
        const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
        val PLACEHOLDER = Regex("""%\d+\$[sd]""")

        /** โฟลเดอร์ resource → ภาษาใน locales_config */
        val LANGUAGES = mapOf(
            "values-th" to "th", "values-zh-rCN" to "zh-CN", "values-zh-rTW" to "zh-TW", "values-ja" to "ja",
            "values-ko" to "ko", "values-vi" to "vi", "values-in" to "in", "values-es" to "es", "values-fr" to "fr",
            "values-de" to "de", "values-pt" to "pt-BR", "values-ru" to "ru", "values-hi" to "hi", "values-ar" to "ar",
        )

        private val OTHER = setOf("other")
        private val ONE = setOf("one", "other")
        private val ROMANCE = setOf("one", "many", "other")
        val PLURAL_QUANTITIES = mapOf(
            "values" to ONE, "values-th" to OTHER, "values-zh-rCN" to OTHER, "values-zh-rTW" to OTHER, "values-ja" to OTHER,
            "values-ko" to OTHER, "values-vi" to OTHER, "values-in" to OTHER, "values-es" to ROMANCE, "values-fr" to ROMANCE,
            "values-de" to ONE, "values-pt" to ROMANCE, "values-ru" to setOf("one", "few", "many", "other"), "values-hi" to ONE,
            "values-ar" to setOf("zero", "one", "two", "few", "many", "other"),
        )
    }
}
