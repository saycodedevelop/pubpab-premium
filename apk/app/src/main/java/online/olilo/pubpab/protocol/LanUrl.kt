package online.olilo.pubpab.protocol

import java.security.SecureRandom

/**
 * ลิงก์ไฟล์ในวง LAN มีสองแบบ (ต้องตรงกับ shared/lan.ts ใน repo pubpab และ desktop/lan/src/url.rs — server ห้องแชทตรวจแบบเดียวกัน)
 * - `https://<IPv4 ในวง>:<port>/f/<fileId>?k=<key>&c=<pin>` — เข้ารหัส แอป 0.7.0 ขึ้นไปใช้แบบนี้อย่างเดียว
 *   pin = SHA-256 ของใบรับรองของคนส่ง (DER) แบบ base64url ไม่มี = (43 ตัว) มากับข้อความในห้องแชท (wss)
 *   คนอื่นใน Wi-Fi เดียวกันจึงปลอมเป็นเครื่องคนส่งไม่ได้
 * - `http://<IPv4 ในวง>:<port>/f/<fileId>?k=<key>` — ไม่เข้ารหัส ไว้ให้หน้าเว็บ (ยอมรับใบรับรองที่เซ็นเองไม่ได้) และแอป 0.6.0 ลงไป
 */
object LanUrl {
    /** ลิงก์ต่อไฟล์ไม่เกินเท่านี้ (แต่ละ IP มีทั้ง https และ http) */
    const val MAX_URLS = 8

    /** IP ของเครื่องที่ใส่ในลิงก์ได้ไม่เกินเท่านี้ */
    const val MAX_ADDRESSES = 4

    /** ลิงก์ที่ผ่านการตรวจแล้ว — [pin] มีเฉพาะ https */
    data class Link(val url: String, val pin: String?) {
        val secure: Boolean get() = pin != null
    }

    private val PATTERN = Regex(
        """^(https?)://(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3}):(\d{2,5})/f/([A-Za-z0-9_-]{8,32})\?k=[A-Za-z0-9_-]{16,64}(?:&c=([A-Za-z0-9_-]{43}))?$""",
    )

    fun build(ip: String, port: Int, fileId: String, key: String) = "http://$ip:$port/f/$fileId?k=$key"

    fun buildHttps(ip: String, port: Int, fileId: String, key: String, pin: String) = "https://$ip:$port/f/$fileId?k=$key&c=$pin"

    /** ตรวจลิงก์ก่อนใช้ — ไม่ยอมให้ลิงก์ในห้องพาแอปไปเรียกที่อื่นนอกวง LAN (null = ใช้ไม่ได้) */
    fun parse(url: String, fileId: String): Link? {
        val g = PATTERN.matchEntire(url)?.groupValues ?: return null
        val https = g[1] == "https"
        val pin = g[8].ifEmpty { null }
        if (https != (pin != null)) return null // https ต้องมี c, http ห้ามมี
        if (g[7] != fileId) return null
        val octets = g.subList(2, 6).map { it.toInt() }
        val port = g[6].toInt()
        if (octets.any { it > 255 } || port < 1024 || port > 65535) return null
        if (!isPrivate(octets[0], octets[1])) return null
        return Link(url, pin)
    }

    fun isValid(url: String, fileId: String): Boolean = parse(url, fileId) != null

    /** 10/8, 172.16/12, 192.168/16 */
    fun isPrivate(a: Int, b: Int): Boolean = a == 10 || (a == 172 && b in 16..31) || (a == 192 && b == 168)

    fun isPrivateIPv4(ip: String): Boolean {
        val parts = ip.split('.').mapNotNull { it.toIntOrNull() }
        return parts.size == 4 && parts.all { it in 0..255 } && isPrivate(parts[0], parts[1])
    }
}

private val random = SecureRandom()
private const val ID_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789_-"

/** id/กุญแจสุ่มแบบ base64url (ตรงกับ PEER_ID_PATTERN ของ server) */
fun randomId(length: Int): String = buildString(length) {
    repeat(length) { append(ID_ALPHABET[random.nextInt(ID_ALPHABET.length)]) }
}
