package online.olilo.pubpab.net

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.asCoroutineDispatcher
import okhttp3.OkHttpClient
import online.olilo.pubpab.protocol.DeviceInfo
import online.olilo.pubpab.protocol.FileMessage
import online.olilo.pubpab.protocol.LanUrl
import online.olilo.pubpab.protocol.Protocol
import online.olilo.pubpab.protocol.ServerMsg
import online.olilo.pubpab.protocol.TextMessage
import online.olilo.pubpab.protocol.randomId
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * คุยกับห้องแชทจริง (wrangler dev ของ repo pubpab) — ข้ามถ้าไม่ได้ตั้ง PUBPAB_TEST_SERVER
 *   PUBPAB_TEST_SERVER=http://127.0.0.1:8787 ./gradlew :app:testDebugUnitTest --tests '*InteropTest*'
 */
class InteropTest {
    private val server = System.getenv("PUBPAB_TEST_SERVER")?.trimEnd('/')

    private class Client(http: OkHttpClient, url: String, name: String, room: String) {
        val inbox = LinkedBlockingQueue<ServerMsg>()
        val up = LinkedBlockingQueue<Boolean>()
        private val scope = CoroutineScope(Executors.newSingleThreadExecutor().asCoroutineDispatcher())
        val socket = ChatSocket(
            client = http, serverUrl = url, userAgent = "PubPab-Android/test", scope = scope,
            hello = { Protocol.hello(null, name, DeviceInfo("mobile", "Android", "แอป PubPab")) },
            onMessage = { inbox.put(it) },
            onConnected = { up.put(it) },
        ).also { it.start(room) }

        inline fun <reified T : ServerMsg> next(match: (T) -> Boolean = { true }): T {
            val end = System.currentTimeMillis() + 10_000
            while (System.currentTimeMillis() < end) {
                val m = inbox.poll(200, TimeUnit.MILLISECONDS) ?: continue
                if (m is T && match(m)) return m
            }
            throw AssertionError("ไม่ได้รับ ${T::class.simpleName}")
        }
    }

    @Test
    fun chatAndLanFileOfferRoundTrip() {
        assumeTrue("ตั้ง PUBPAB_TEST_SERVER ก่อน", server != null)
        val http = OkHttpClient()
        val room = (100_000..999_999).random().toString()

        val a = Client(http, server!!, "แอปเครื่อง A", room)
        val welcomeA = a.next<ServerMsg.Welcome>()
        assertEquals(true, a.up.poll(1, TimeUnit.SECONDS))
        assertEquals("code", welcomeA.room.kind)
        assertEquals(room, welcomeA.room.code)
        assertEquals("แอปเครื่อง A", welcomeA.you.name)

        val b = Client(http, server, "แอปเครื่อง B", room)
        b.next<ServerMsg.Welcome>()
        assertEquals("แอปเครื่อง B", a.next<ServerMsg.PeerJoin>().peer.name)

        a.socket.send(Protocol.chat("สวัสดีจากแอป 👋"))
        assertEquals("สวัสดีจากแอป 👋", (b.next<ServerMsg.Message> { it.message is TextMessage }.message as TextMessage).text)

        // ไฟล์ LAN: server ต้องยอมรับลิงก์ที่แอปสร้าง แล้วส่งต่อครบทุกช่อง
        val id = randomId(12)
        val urls = listOf(LanUrl.build("192.168.1.20", LanServer.DEFAULT_PORT, id, randomId(24)), LanUrl.build("10.0.0.7", 50123, id, randomId(24)))
        a.socket.send(Protocol.fileOffer(id, "คลิป งานวัด.mp4", 123_456_789L, "video/mp4", urls))
        val file = (b.next<ServerMsg.Message> { it.message is FileMessage }.message as FileMessage).file
        assertEquals(id, file.id)
        assertEquals("คลิป งานวัด.mp4", file.name)
        assertEquals(123_456_789L, file.size)
        assertEquals("lan", file.transport)
        assertEquals(urls, file.lan)

        // ลิงก์นอกวง → server ปัดตก
        a.socket.send(Protocol.fileOffer(randomId(12), "x.bin", 1, "application/octet-stream", listOf("http://8.8.8.8:47823/f/zzzzzzzzzzzz?k=${randomId(24)}")))
        assertEquals("bad-request", a.next<ServerMsg.Error>().code)

        b.socket.stop()
        a.next<ServerMsg.PeerLeave>()
        a.socket.stop()
    }

    /**
     * แอปแชร์ไฟล์ → หน้าเว็บ (Chrome ผ่าน Playwright) กดรับ แล้วโหลดจาก LanServer จริง
     * ต้องรันคู่กับสคริปต์ Playwright ที่เปิดห้อง PUBPAB_TEST_WEB_ROOM และพาลิงก์ 192.168.77.77 มาที่ 127.0.0.1
     */
    @Test
    fun serveFileToWebPage() {
        val room = System.getenv("PUBPAB_TEST_WEB_ROOM")
        assumeTrue("ตั้ง PUBPAB_TEST_SERVER และ PUBPAB_TEST_WEB_ROOM ก่อน", server != null && room != null)
        val lan = LanServer(java.net.InetAddress.getLoopbackAddress())
        val port = lan.start(LanServer.DEFAULT_PORT)
        val data = ByteArray(40 * 1024 * 1024) { (it % 251).toByte() }
        val shared = lan.share(object : LanServer.Source {
            override val name = "จากแอป.bin"
            override val size = data.size.toLong()
            override val mime = "application/octet-stream"
            override fun open(offset: Long) = java.io.ByteArrayInputStream(data, offset.toInt(), data.size - offset.toInt())
        })
        val app = Client(OkHttpClient(), server!!, "มือถือแอปจริง", room!!)
        app.next<ServerMsg.Welcome>()
        app.socket.send(
            Protocol.fileOffer(shared.id, shared.source.name, shared.source.size, shared.source.mime, listOf(LanUrl.build("192.168.77.77", port, shared.id, shared.key))),
        )
        val end = System.currentTimeMillis() + 120_000
        while (shared.completed.get() == 0 && System.currentTimeMillis() < end) Thread.sleep(200)
        assertEquals("หน้าเว็บต้องโหลดครบ 1 ครั้ง", 1, shared.completed.get())
        app.socket.stop()
        lan.stop()
    }
}
