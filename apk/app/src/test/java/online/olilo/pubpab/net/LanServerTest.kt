package online.olilo.pubpab.net

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import kotlin.random.Random

/** server จริงบน 127.0.0.1 + client จริง (OkHttp) */
class LanServerTest {
    private val server = LanServer(InetAddress.getLoopbackAddress())
    private val http = OkHttpClient()
    private var port = 0

    private class Bytes(override val name: String, val data: ByteArray, override val mime: String = "application/octet-stream") : LanServer.Source {
        override val size get() = data.size.toLong()
        override fun open(offset: Long): InputStream = ByteArrayInputStream(data, offset.toInt(), data.size - offset.toInt())
    }

    @Before
    fun setUp() {
        port = server.start(preferredPort = 0)
    }

    @After
    fun tearDown() = server.stop()

    private fun url(s: LanServer.Shared, key: String = s.key) = "http://127.0.0.1:$port/f/${s.id}?k=$key"

    private fun get(url: String, vararg headers: Pair<String, String>) =
        http.newCall(Request.Builder().url(url).apply { headers.forEach { (k, v) -> header(k, v) } }.build()).execute()

    @Test
    fun servesWholeFileWithCors() {
        val data = Random.nextBytes(3 * 1024 * 1024 + 17)
        val s = server.share(Bytes("วิดีโอ งานวัด.mp4", data, "video/mp4"))
        get(url(s)).use { res ->
            assertEquals(200, res.code)
            assertEquals("*", res.header("Access-Control-Allow-Origin"))
            assertEquals("video/mp4", res.header("Content-Type"))
            assertEquals(data.size.toString(), res.header("Content-Length"))
            assertTrue(res.header("Content-Disposition")!!.contains("%E0%B8%A7")) // ชื่อไทยถูก encode
            assertArrayEquals(data, res.body!!.bytes())
        }
        assertEquals(1, s.completed.get())
        assertEquals(0, s.active.get())
    }

    @Test
    fun rangeAndHead() {
        val data = Random.nextBytes(1000)
        val s = server.share(Bytes("a.bin", data))
        get(url(s), "Range" to "bytes=100-199").use { res ->
            assertEquals(206, res.code)
            assertEquals("bytes 100-199/1000", res.header("Content-Range"))
            assertArrayEquals(data.copyOfRange(100, 200), res.body!!.bytes())
        }
        get(url(s), "Range" to "bytes=5000-").use { assertEquals(416, it.code) }
        http.newCall(Request.Builder().url(url(s)).head().build()).execute().use {
            assertEquals(200, it.code)
            assertEquals("1000", it.header("Content-Length"))
        }
        assertEquals(0, s.completed.get()) // โหลดบางส่วน/HEAD ไม่นับว่าส่งครบ
    }

    @Test
    fun privateNetworkPreflight() {
        val s = server.share(Bytes("a.bin", ByteArray(1)))
        http.newCall(
            Request.Builder().url(url(s)).method("OPTIONS", null)
                .header("Origin", "https://pubpab.olilo.online")
                .header("Access-Control-Request-Private-Network", "true")
                .build(),
        ).execute().use {
            assertEquals(204, it.code)
            assertEquals("true", it.header("Access-Control-Allow-Private-Network"))
            assertEquals("*", it.header("Access-Control-Allow-Origin"))
        }
    }

    @Test
    fun wrongKeyOrUnsharedIs404() {
        val s = server.share(Bytes("a.bin", ByteArray(10)))
        get(url(s, key = "x".repeat(24))).use { assertEquals(404, it.code) }
        get("http://127.0.0.1:$port/f/${s.id}").use { assertEquals(404, it.code) }
        get("http://127.0.0.1:$port/").use { assertEquals(404, it.code) }
        http.newCall(Request.Builder().url(url(s)).post(ByteArray(0).toRequestBody()).build()).execute().use { assertEquals(405, it.code) }
        server.unshare(s.id)
        get(url(s)).use { assertEquals(404, it.code) }
    }

    @Test
    fun fetcherDownloadsAndChecksSize() = runBlocking {
        val data = Random.nextBytes(5 * 1024 * 1024)
        val s = server.share(Bytes("big.bin", data))
        val fetcher = LanFetcher(http)

        // ลิงก์แรกตาย (port ปิด) ลิงก์สองใช้ได้ → ต้องได้ไฟล์ครบ
        val out = ByteArrayOutputStream()
        var last = 0L
        fetcher.fetchFrom(listOf("http://127.0.0.1:1/f/${s.id}?k=${s.key}", url(s)), data.size.toLong(), out) { last = it }
        assertArrayEquals(data, out.toByteArray())
        assertEquals(data.size.toLong(), last)

        // ขนาดที่ประกาศไม่ตรง → ต้อง throw (ผู้เรียกจะลบไฟล์ทิ้ง)
        try {
            fetcher.fetchFrom(listOf(url(s)), data.size + 1L, ByteArrayOutputStream()) {}
            fail("should throw on short file")
        } catch (_: IOException) {
        }

        // ลิงก์นอกวง LAN ห้ามโหลด
        try {
            fetcher.fetch(s.id, listOf(url(s)), data.size.toLong(), ByteArrayOutputStream()) {}
            fail("loopback link must be rejected")
        } catch (_: LanUnreachable) {
        }
    }

    @Test
    fun parallelDownloads() = runBlocking {
        val data = Random.nextBytes(2 * 1024 * 1024)
        val s = server.share(Bytes("p.bin", data))
        val fetcher = LanFetcher(http)
        val results = (1..6).map {
            async(kotlinx.coroutines.Dispatchers.IO) {
                ByteArrayOutputStream().also { out -> fetcher.fetchFrom(listOf(url(s)), data.size.toLong(), out) {} }.toByteArray()
            }
        }.awaitAll()
        results.forEach { assertArrayEquals(data, it) }
        assertEquals(6, s.completed.get())
    }
}
