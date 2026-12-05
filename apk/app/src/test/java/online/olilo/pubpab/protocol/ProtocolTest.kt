package online.olilo.pubpab.protocol

import online.olilo.pubpab.Identity
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtocolTest {
    private val peer = """{"id":"peerAAAA1111","name":"แมวสีทอง","device":{"type":"desktop","os":"Windows","browser":"Chrome"}}"""

    @Test
    fun welcomeWithHistory() {
        val key = "k".repeat(24)
        val pin = "p".repeat(43)
        val https = "https://192.168.1.20:47823/f/fileAAAA1111?k=$key&c=$pin"
        val http = "http://192.168.1.20:47823/f/fileAAAA1111?k=$key"
        val oldApp = "http://192.168.1.21:47823/f/fileCCCC3333?k=$key"
        val msg = Protocol.parse(
            """{"t":"welcome","you":$peer,"token":"x","room":{"kind":"code","code":"123456"},"peers":[$peer],
               "history":[
                 {"id":"m1","ts":1,"kind":"text","from":$peer,"text":"สวัสดี"},
                 {"id":"m2","ts":2,"kind":"file","from":$peer,"file":{"id":"fileAAAA1111","name":"a.mp4","size":10,"mime":"video/mp4","transport":"lan","lan":["$https","$http","http://8.8.8.8:47823/f/fileAAAA1111?k=$key"],"url":"","preview":false,"expiresAt":0}},
                 {"id":"m3","ts":3,"kind":"file","from":$peer,"file":{"id":"fileBBBB2222","name":"b.bin","size":5,"mime":"","transport":"p2p","url":"","preview":false,"expiresAt":0}},
                 {"id":"m4","ts":4,"kind":"poll","from":$peer},
                 {"id":"m5","ts":5,"kind":"file","from":$peer,"file":{"id":"fileCCCC3333","name":"c.bin","size":5,"mime":"","transport":"lan","lan":["$oldApp"],"url":"","preview":false,"expiresAt":0}}
               ],
               "config":{"mode":"web","maxTextLength":2000,"maxNameLength":32,"maxFileSize":0,"fileTtlMs":0,"iceServers":[]}}""",
        ) as ServerMsg.Welcome
        assertEquals("แมวสีทอง", msg.you.name)
        assertEquals(RoomInfo("code", "123456"), msg.room)
        assertEquals(2000, msg.config.maxTextLength)
        assertEquals(4, msg.history.size) // ชนิดที่ไม่รู้จักข้ามไป
        val file = msg.history[1] as FileMessage
        assertEquals(listOf(https, http), file.file.lan) // ลิงก์นอกวงถูกตัดทิ้ง
        assertTrue(file.receivableInApp)
        assertFalse(file.fromOutdatedApp)
        val web = msg.history[2] as FileMessage
        assertEquals("p2p", web.file.transport)
        assertFalse(web.receivableInApp)
        assertFalse(web.fromOutdatedApp)
        // แอปรุ่นเก่ามีแต่ลิงก์ http → รับในแอปไม่ได้ ต้องให้คนส่งอัปเดต
        val old = msg.history[3] as FileMessage
        assertEquals(listOf(oldApp), old.file.lan)
        assertFalse(old.receivableInApp)
        assertTrue(old.fromOutdatedApp)
    }

    @Test
    fun autoRoomHasNoCode() {
        val msg = Protocol.parse("""{"t":"welcome","you":$peer,"room":{"kind":"auto"},"peers":[],"history":[],"config":{}}""") as ServerMsg.Welcome
        assertNull(msg.room.code)
    }

    @Test
    fun otherMessages() {
        assertEquals(ServerMsg.PeerLeave("abc"), Protocol.parse("""{"t":"peer-leave","id":"abc"}"""))
        assertEquals(ServerMsg.Error("join-limited", "ช้าก่อน"), Protocol.parse("""{"t":"error","code":"join-limited","message":"ช้าก่อน"}"""))
        assertEquals(
            ServerMsg.Error("room-full", "ห้องเต็มแล้ว", limit = 8),
            Protocol.parse("""{"t":"error","code":"room-full","message":"ห้องเต็มแล้ว","limit":8}"""),
        )
        assertNull(Protocol.parse("""{"t":"signal","from":"x","data":{}}"""))
        assertNull(Protocol.parse("pong"))
        assertNull(Protocol.parse("""{"t":"message"}"""))
    }

    @Test
    fun outgoingShapes() {
        val hello = JSONObject(Protocol.hello(null, "เต่าสีฟ้า", online.olilo.pubpab.protocol.DeviceInfo("mobile", "Android", "แอป PubPab")))
        assertEquals("hello", hello.getString("t"))
        assertTrue(!hello.has("id"))
        assertEquals("mobile", hello.getJSONObject("device").getString("type"))

        val offer = JSONObject(Protocol.fileOffer("fileAAAA1111", "รูป.jpg", 99, "image/jpeg", listOf("u1"))).getJSONObject("file")
        assertEquals("lan", offer.getString("transport"))
        assertEquals(99L, offer.getLong("size"))
        assertEquals("u1", offer.getJSONArray("lan").getString(0))
    }

    /** limit เป็นตัวเลขเสริม (server เก่าไม่ส่งมา) — ค่าแปลก ๆ ถือว่าไม่มี */
    @Test
    fun errorLimit() {
        fun limitOf(json: String) = (Protocol.parse("""{"t":"error","code":"too-long","message":"x"$json}""") as ServerMsg.Error).limit
        assertEquals(4000, limitOf(""","limit":4000"""))
        assertEquals(15, limitOf(""","limit":15.0"""))
        assertNull(limitOf(""))
        assertNull(limitOf(""","limit":null"""))
        assertNull(limitOf(""","limit":0"""))
        assertNull(limitOf(""","limit":-3"""))
        assertNull(limitOf(""","limit":"8""""))
        // message หายก็ยังอ่านได้ (แอปไม่ใช้ข้อความไทยของ server อยู่แล้ว)
        assertEquals(ServerMsg.Error("rate-limited", "", null), Protocol.parse("""{"t":"error","code":"rate-limited"}"""))
    }

    @Test
    fun report() {
        val json = JSONObject(Protocol.report("msgAAAA1111", ReportReason.Child))
        assertEquals("report", json.getString("t"))
        assertEquals("msgAAAA1111", json.getString("id"))
        assertEquals("child", json.getString("reason"))
        assertEquals(listOf("spam", "abuse", "sexual", "child", "violence", "illegal", "other"), ReportReason.entries.map { it.wire })

        assertEquals(ServerMsg.Reported("m1", true), Protocol.parse("""{"t":"reported","id":"m1","ok":true}"""))
        assertEquals(ServerMsg.Reported("m1", false), Protocol.parse("""{"t":"reported","id":"m1","ok":false}"""))
        // ok หาย = ถือว่ารายงานไม่สำเร็จ
        assertEquals(ServerMsg.Reported("m1", false), Protocol.parse("""{"t":"reported","id":"m1"}"""))
        assertNull(Protocol.parse("""{"t":"reported"}"""))
    }

    @Test
    fun roomCodes() {
        repeat(50) { assertTrue(Protocol.ROOM_CODE.matches(Identity.randomRoomCode())) }
    }
}
