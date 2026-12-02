package online.olilo.pubpab.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException

class HttpTest {
    @Test
    fun parsesRequest() {
        val raw = "GET /f/abcDEF123456?k=secret&x=1 HTTP/1.1\r\nHost: 192.168.1.5\r\nRange: bytes=10-\r\n\r\n"
        val req = HttpRequest.read(ByteArrayInputStream(raw.toByteArray()))!!
        assertEquals("GET", req.method)
        assertEquals("/f/abcDEF123456", req.path)
        assertEquals("secret", req.query["k"])
        assertEquals("bytes=10-", req.header("Range"))
    }

    @Test
    fun rejectsGarbage() {
        assertNull(HttpRequest.read(ByteArrayInputStream("GET /".toByteArray()))) // ปิดก่อนจบ header
        assertNull(HttpRequest.parse("HELLO\r\n\r\n"))
    }

    @Test(expected = IOException::class)
    fun headerTooLarge() {
        HttpRequest.read(ByteArrayInputStream(("GET / HTTP/1.1\r\nX: " + "a".repeat(10_000)).toByteArray()))
    }

    @Test
    fun ranges() {
        assertEquals(ByteRange.Full, ByteRange.parse(null, 100))
        assertEquals(ByteRange.Part(10, 99), ByteRange.parse("bytes=10-", 100))
        assertEquals(ByteRange.Part(10, 19), ByteRange.parse("bytes=10-19", 100))
        assertEquals(ByteRange.Part(90, 99), ByteRange.parse("bytes=90-500", 100))
        assertEquals(ByteRange.Part(80, 99), ByteRange.parse("bytes=-20", 100))
        assertEquals(ByteRange.Part(0, 99), ByteRange.parse("bytes=-500", 100))
        assertEquals(ByteRange.Unsatisfiable, ByteRange.parse("bytes=100-", 100))
        assertEquals(ByteRange.Unsatisfiable, ByteRange.parse("bytes=20-10", 100))
        assertEquals(ByteRange.Full, ByteRange.parse("bytes=0-1,5-6", 100)) // หลายช่วง → ส่งทั้งไฟล์
        assertEquals(ByteRange.Full, ByteRange.parse("items=1-2", 100))
    }
}
