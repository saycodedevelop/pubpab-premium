package online.olilo.pubpab.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** ต้องตัดสินแบบเดียวกับ shared/lan.ts ของ server (ไม่งั้น server ปัดตกไฟล์ที่แอปประกาศ) และ desktop/lan/src/url.rs */
class LanUrlTest {
    private val id = "abcDEF123_-x"
    private val key = "k".repeat(24)
    private val pin = "AbC-_0123456789abcdefghijklmnopqrstuvwxyzAB" // 43 ตัว

    @Test
    fun acceptsPrivateRangesBothForms() {
        assertEquals(43, pin.length)
        for (ip in listOf("10.0.0.5", "172.16.1.2", "172.31.255.255", "192.168.1.20")) {
            val http = LanUrl.build(ip, 47823, id, key)
            assertEquals("http://$ip:47823/f/$id?k=$key", http)
            assertEquals(LanUrl.Link(http, null), LanUrl.parse(http, id))

            val https = LanUrl.buildHttps(ip, 47823, id, key, pin)
            assertEquals("https://$ip:47823/f/$id?k=$key&c=$pin", https)
            val link = LanUrl.parse(https, id)!!
            assertTrue(link.secure)
            assertEquals(pin, link.pin)
        }
    }

    @Test
    fun rejectsEverythingElse() {
        val bad = listOf(
            "http://8.8.8.8:47823/f/$id?k=$key", // ข้างนอก
            "https://8.8.8.8:47823/f/$id?k=$key&c=$pin",
            "http://127.0.0.1:47823/f/$id?k=$key", // loopback
            "https://127.0.0.1:47823/f/$id?k=$key&c=$pin",
            "http://172.32.0.1:47823/f/$id?k=$key",
            "http://192.168.1.20:80/f/$id?k=$key", // port ต่ำ
            "https://192.168.1.20:443/f/$id?k=$key&c=$pin",
            "http://192.168.1.20:70000/f/$id?k=$key",
            "http://192.168.1.300:47823/f/$id?k=$key",
            "https://192.168.1.20:47823/f/$id?k=$key", // https ต้องมี c
            "http://192.168.1.20:47823/f/$id?k=$key&c=$pin", // http ห้ามมี c
            "https://192.168.1.20:47823/f/$id?k=$key&c=${pin.dropLast(1)}", // c สั้นไป
            "https://192.168.1.20:47823/f/$id?k=$key&c=${pin}A", // c ยาวไป
            "https://192.168.1.20:47823/f/$id?k=$key&c=${pin.dropLast(1)}=", // padding / ตัวที่ไม่ใช่ base64url
            "https://192.168.1.20:47823/f/$id?k=$key&c=${pin.dropLast(1)}+",
            "https://192.168.1.20:47823/f/$id?c=$pin&k=$key", // ลำดับต้องเป็น k แล้ว c
            "https://192.168.1.20:47823/f/$id?k=$key&c=$pin&x=1",
            "ftp://192.168.1.20:47823/f/$id?k=$key",
            "http://192.168.1.20:47823/f/otherid123?k=$key", // id ไม่ตรงไฟล์
            "https://192.168.1.20:47823/f/otherid123?k=$key&c=$pin",
            "http://192.168.1.20:47823/f/$id?k=short",
            "http://192.168.1.20:47823/f/$id?k=$key&x=1",
            "http://example.com:47823/f/$id?k=$key",
        )
        for (url in bad) {
            assertFalse(url, LanUrl.isValid(url, id))
            assertNull(url, LanUrl.parse(url, id))
        }
    }

    @Test
    fun privateIPv4() {
        assertTrue(LanUrl.isPrivateIPv4("192.168.0.1"))
        assertFalse(LanUrl.isPrivateIPv4("100.64.0.1")) // CGNAT ของเน็ตมือถือ
        assertFalse(LanUrl.isPrivateIPv4("fe80::1"))
    }

    @Test
    fun randomIdsMatchServerPattern() {
        val pattern = Regex("^[A-Za-z0-9_-]{8,32}$")
        repeat(200) {
            val id = randomId(12)
            assertEquals(12, id.length)
            assertTrue(pattern.matches(id))
        }
    }
}
