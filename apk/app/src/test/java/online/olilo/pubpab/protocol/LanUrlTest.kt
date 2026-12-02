package online.olilo.pubpab.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** ต้องตัดสินแบบเดียวกับ shared/lan.ts ของ server (ไม่งั้น server ปัดตกไฟล์ที่แอปประกาศ) */
class LanUrlTest {
    private val id = "abcDEF123_-x"
    private val key = "k".repeat(24)

    @Test
    fun acceptsPrivateRanges() {
        for (ip in listOf("10.0.0.5", "172.16.1.2", "172.31.255.255", "192.168.1.20")) {
            assertTrue(ip, LanUrl.isValid(LanUrl.build(ip, 47823, id, key), id))
        }
    }

    @Test
    fun rejectsEverythingElse() {
        val bad = listOf(
            "http://8.8.8.8:47823/f/$id?k=$key", // ข้างนอก
            "http://127.0.0.1:47823/f/$id?k=$key", // loopback
            "http://172.32.0.1:47823/f/$id?k=$key",
            "http://192.168.1.20:80/f/$id?k=$key", // port ต่ำ
            "http://192.168.1.20:70000/f/$id?k=$key",
            "http://192.168.1.300:47823/f/$id?k=$key",
            "https://192.168.1.20:47823/f/$id?k=$key",
            "http://192.168.1.20:47823/f/otherid123?k=$key", // id ไม่ตรงไฟล์
            "http://192.168.1.20:47823/f/$id?k=short",
            "http://192.168.1.20:47823/f/$id?k=$key&x=1",
            "http://example.com:47823/f/$id?k=$key",
        )
        for (url in bad) assertFalse(url, LanUrl.isValid(url, id))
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
