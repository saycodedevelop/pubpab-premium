package online.olilo.pubpab

import online.olilo.pubpab.protocol.ClientConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import kotlin.random.Random

class RandomNamesTest {
    @Test
    fun everyNameFitsTheServerLimit() {
        for ((lang, words) in RandomNames.LANGUAGES) {
            val all = words.all()
            assertEquals(lang, words.things.size * words.colors.size, all.toSet().size) // ไม่ซ้ำกัน
            for (name in all) {
                assertTrue("$lang: \"$name\" ยาวเกิน", name.length <= ClientConfig.DEFAULT.maxNameLength)
                assertEquals("$lang: \"$name\" มีช่องว่างเกิน", name.trim(), name)
                assertTrue(lang, name.isNotBlank())
            }
        }
    }

    @Test
    fun languageFollowsAppLocale() {
        val cases = mapOf(
            "th-TH" to "th", "en-US" to "en", "it-IT" to "en", "zh-CN" to "zh-CN", "zh" to "zh-CN",
            "zh-Hans-HK" to "zh-CN", "zh-TW" to "zh-TW", "zh-HK" to "zh-TW", "zh-Hant-HK" to "zh-TW",
            "ja-JP" to "ja", "ko-KR" to "ko", "vi-VN" to "vi", "id-ID" to "id", "es-MX" to "es", "fr-CA" to "fr",
            "de-AT" to "de", "pt-PT" to "pt", "pt-BR" to "pt", "ru-RU" to "ru", "hi-IN" to "hi", "ar-EG" to "ar",
        )
        for ((tag, lang) in cases) assertEquals(tag, lang, RandomNames.languageOf(Locale.forLanguageTag(tag)))
        // Android ยังใช้รหัสเก่า "in" แทนอินโดนีเซีย
        @Suppress("DEPRECATION")
        assertEquals("id", RandomNames.languageOf(Locale("in", "ID")))
    }

    @Test
    fun thaiNameIsThingPlusColor() {
        repeat(30) {
            val name = Identity.randomName(Locale.forLanguageTag("th"), Random(it))
            assertTrue(name, RandomNames.LANGUAGES.getValue("th").all().contains(name))
            assertTrue(name, name.contains("สี"))
        }
    }

    /** de/ru/ar: สีต้องผันตามเพศของคำนาม (เหมือนเว็บ) */
    @Test
    fun colorAgreesWithGender() {
        val de = RandomNames.LANGUAGES.getValue("de").all()
        assertTrue(de.contains("Blaue Katze"))
        assertTrue(de.contains("Blauer Elefant"))
        assertTrue(de.contains("Rosa Katze")) // rosa/lila/orange ไม่ผัน
        assertTrue(de.none { it.startsWith("Rosae") || it.startsWith("Rosaer") })

        val ru = RandomNames.LANGUAGES.getValue("ru").all()
        assertTrue(ru.contains("Синяя Панда"))
        assertTrue(ru.contains("Синий Кот"))
        assertTrue(ru.none { it == "Синий Панда" })

        val ar = RandomNames.LANGUAGES.getValue("ar").all()
        assertTrue(ar.contains("السلحفاة الزرقاء"))
        assertTrue(ar.contains("القط الأزرق"))
        assertTrue(ar.none { it == "القط الزرقاء" })
    }

    @Test
    fun wordOrderPerLanguage() {
        assertTrue(RandomNames.LANGUAGES.getValue("en").all().contains("Blue Cat"))
        assertTrue(RandomNames.LANGUAGES.getValue("zh-CN").all().contains("蓝色猫咪"))
        assertTrue(RandomNames.LANGUAGES.getValue("ko").all().contains("파란 고양이"))
        assertTrue(RandomNames.LANGUAGES.getValue("vi").all().contains("Mèo Xanh"))
        assertTrue(RandomNames.LANGUAGES.getValue("fr").all().contains("Chat Rose"))
    }
}
