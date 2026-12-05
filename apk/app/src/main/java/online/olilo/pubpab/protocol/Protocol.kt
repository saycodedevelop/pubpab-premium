package online.olilo.pubpab.protocol

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/*
 * ข้อความระหว่างแอปกับห้องแชท PubPab (ฝั่งเว็บ: shared/protocol.ts ใน repo pubpab)
 * แอปใช้แค่ส่วนที่ต้องใช้: แชท, เปลี่ยนชื่อ, ประกาศไฟล์ LAN, รายงานข้อความ — ไม่มี WebRTC
 */

data class DeviceInfo(val type: String, val os: String, val browser: String)

data class Peer(val id: String, val name: String, val device: DeviceInfo)

data class FileMeta(
    val id: String,
    val name: String,
    val size: Long,
    val mime: String,
    /** server = อยู่บน server LAN, p2p = อยู่ใน browser คนส่ง (WebRTC), lan = อยู่ในแอปคนส่ง */
    val transport: String,
    /** ลิงก์โหลดตรงจากแอปคนส่งในวง LAN */
    val lan: List<String>,
)

sealed interface ChatMessage {
    val id: String
    val ts: Long
    val from: Peer
}

data class TextMessage(override val id: String, override val ts: Long, override val from: Peer, val text: String) : ChatMessage

data class FileMessage(override val id: String, override val ts: Long, override val from: Peer, val file: FileMeta) : ChatMessage {
    /**
     * แอปรับได้เฉพาะไฟล์ที่มีลิงก์ LAN แบบ https (ไฟล์จาก browser ต้องรับผ่าน WebRTC ในเว็บ)
     * ลิงก์ใน [FileMeta.lan] ผ่าน LanUrl.parse มาแล้วตอนอ่านข้อความ
     */
    val receivableInApp: Boolean get() = file.lan.any { it.startsWith("https://") }

    /** คนส่งใช้แอป PubPab รุ่นเก่า (มีแต่ลิงก์ http) — ต้องให้คนส่งอัปเดตแอปก่อน */
    val fromOutdatedApp: Boolean get() = file.lan.isNotEmpty() && !receivableInApp
}

/** เหตุผลที่รายงานข้อความ ([wire] ตรงกับ ReportReason ของ server) — เรียงตามที่แสดงในหน้าต่างรายงาน */
enum class ReportReason(val wire: String) {
    Spam("spam"),
    Abuse("abuse"),
    Sexual("sexual"),
    Child("child"),
    Violence("violence"),
    Illegal("illegal"),
    Other("other"),
}

/** auto = จับกลุ่มตาม IP สาธารณะ (Wi-Fi เดียวกัน), code = ห้องรหัส 6 หลัก */
data class RoomInfo(val kind: String, val code: String?)

data class ClientConfig(val maxTextLength: Int, val maxNameLength: Int) {
    companion object {
        val DEFAULT = ClientConfig(maxTextLength = 4000, maxNameLength = 32)
    }
}

sealed interface ServerMsg {
    data class Welcome(
        val you: Peer,
        val room: RoomInfo,
        val peers: List<Peer>,
        val history: List<ChatMessage>,
        val config: ClientConfig,
    ) : ServerMsg

    data class PeerJoin(val peer: Peer) : ServerMsg
    data class PeerLeave(val id: String) : ServerMsg
    data class PeerUpdate(val peer: Peer) : ServerMsg
    data class Message(val message: ChatMessage) : ServerMsg

    /** server ได้รายงานแล้ว — ok = false: ข้อความนี้ไม่อยู่ในประวัติของห้องแล้ว (หรือเป็นข้อความของเราเอง) */
    data class Reported(val id: String, val ok: Boolean) : ServerMsg
    /**
     * message = ข้อความภาษาไทยจาก server (แอปแปลเองตาม code)
     * limit = ตัวเลขประกอบ (ถ้ามี): room-full = คนสูงสุด, too-long = ตัวอักษรสูงสุด, join-limited = นาทีที่ต้องรอ
     */
    data class Error(val code: String, val message: String, val limit: Int? = null) : ServerMsg
}

object Protocol {
    /** ส่งทุก 25 วิ กัน Cloudflare ตัดการเชื่อมต่อที่เงียบนาน — server ตอบ "pong" */
    const val PING = "ping"
    const val PONG = "pong"

    /** error ที่เข้าห้องไม่ได้ — ต่อซ้ำก็ไม่ผ่าน ต้องหยุดแล้วให้ผู้ใช้เลือกเอง */
    val FATAL_ERRORS = setOf("room-full", "join-limited")

    val ROOM_CODE = Regex("^[0-9]{6}$")

    /** null = ไม่ใช่ข้อความที่แอปใช้ (เช่น signal ของ WebRTC) หรือรูปแบบผิด */
    fun parse(text: String): ServerMsg? = try {
        val o = JSONObject(text)
        when (o.getString("t")) {
            "welcome" -> {
                val config = o.optJSONObject("config")
                ServerMsg.Welcome(
                    you = peer(o.getJSONObject("you")),
                    room = o.getJSONObject("room").let { RoomInfo(it.getString("kind"), it.optStringOrNull("code")) },
                    peers = o.getJSONArray("peers").objects().map(::peer),
                    history = o.getJSONArray("history").objects().mapNotNull(::message),
                    config = ClientConfig(
                        maxTextLength = config?.optInt("maxTextLength", ClientConfig.DEFAULT.maxTextLength) ?: ClientConfig.DEFAULT.maxTextLength,
                        maxNameLength = config?.optInt("maxNameLength", ClientConfig.DEFAULT.maxNameLength) ?: ClientConfig.DEFAULT.maxNameLength,
                    ),
                )
            }
            "peer-join" -> ServerMsg.PeerJoin(peer(o.getJSONObject("peer")))
            "peer-leave" -> ServerMsg.PeerLeave(o.getString("id"))
            "peer-update" -> ServerMsg.PeerUpdate(peer(o.getJSONObject("peer")))
            "message" -> message(o.getJSONObject("message"))?.let(ServerMsg::Message)
            "reported" -> ServerMsg.Reported(o.getString("id"), o.optBoolean("ok", false))
            "error" -> ServerMsg.Error(o.getString("code"), o.optString("message"), o.positiveIntOrNull("limit"))
            else -> null
        }
    } catch (_: JSONException) {
        null
    }

    fun hello(id: String?, name: String, device: DeviceInfo): String = JSONObject()
        .put("t", "hello")
        .apply { if (id != null) put("id", id) }
        .put("name", name)
        .put("device", JSONObject().put("type", device.type).put("os", device.os).put("browser", device.browser))
        .toString()

    fun chat(text: String): String = JSONObject().put("t", "chat").put("text", text).toString()

    fun rename(name: String): String = JSONObject().put("t", "rename").put("name", name).toString()

    /** รายงานข้อความให้ทีมงานตรวจ — server เก็บสำเนาข้อความจากประวัติห้องเอง (ไม่เชื่อสิ่งที่แอปส่งมา) */
    fun report(messageId: String, reason: ReportReason): String =
        JSONObject().put("t", "report").put("id", messageId).put("reason", reason.wire).toString()

    /** ประกาศไฟล์ที่แอปเปิดให้โหลดผ่าน LAN */
    fun fileOffer(id: String, name: String, size: Long, mime: String, lan: List<String>): String = JSONObject()
        .put("t", "file-offer")
        .put(
            "file",
            JSONObject()
                .put("id", id)
                .put("name", name)
                .put("size", size)
                .put("mime", mime)
                .put("transport", "lan")
                .put("lan", JSONArray(lan)),
        )
        .toString()

    private fun peer(o: JSONObject): Peer {
        val d = o.getJSONObject("device")
        return Peer(
            id = o.getString("id"),
            name = o.getString("name"),
            device = DeviceInfo(d.optString("type", "desktop"), d.optString("os"), d.optString("browser")),
        )
    }

    private fun message(o: JSONObject): ChatMessage? {
        val id = o.getString("id")
        val ts = o.getLong("ts")
        val from = peer(o.getJSONObject("from"))
        return when (o.getString("kind")) {
            "text" -> TextMessage(id, ts, from, o.getString("text"))
            "file" -> {
                val f = o.getJSONObject("file")
                FileMessage(
                    id, ts, from,
                    FileMeta(
                        id = f.getString("id"),
                        name = f.getString("name"),
                        size = f.getLong("size"),
                        mime = f.optString("mime", "application/octet-stream"),
                        transport = f.optString("transport", "p2p"),
                        lan = f.optJSONArray("lan")?.let { a -> (0 until a.length()).map { a.getString(it) } }
                            ?.filter { LanUrl.isValid(it, f.getString("id")) }
                            .orEmpty(),
                    ),
                )
            }
            else -> null
        }
    }

    private fun JSONArray.objects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }

    private fun JSONObject.optStringOrNull(key: String): String? = if (has(key) && !isNull(key)) getString(key) else null

    /** ตัวเลขที่ไม่ใช่ตัวเลข / 0 / ติดลบ = ไม่มี (เว็บก็ถือว่าไม่มีเหมือนกัน) */
    private fun JSONObject.positiveIntOrNull(key: String): Int? = (opt(key) as? Number)?.toInt()?.takeIf { it > 0 }
}
