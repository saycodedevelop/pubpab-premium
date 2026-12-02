package online.olilo.pubpab.protocol

import java.security.SecureRandom

/**
 * ลิงก์ไฟล์ในวง LAN: http://<IPv4 ในวง>:<port>/f/<fileId>?k=<key>
 * ต้องตรงกับ shared/lan.ts ใน repo pubpab — server ห้องแชทตรวจแบบเดียวกัน
 */
object LanUrl {
    const val MAX_URLS = 4

    private val PATTERN =
        Regex("""^http://(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3}):(\d{2,5})/f/([A-Za-z0-9_-]{8,32})\?k=[A-Za-z0-9_-]{16,64}$""")

    fun build(ip: String, port: Int, fileId: String, key: String) = "http://$ip:$port/f/$fileId?k=$key"

    /** ใช้ก่อนโหลดด้วย — ไม่ยอมให้ลิงก์ในห้องพาแอปไปเรียกที่อื่นนอกวง LAN */
    fun isValid(url: String, fileId: String): Boolean {
        val m = PATTERN.matchEntire(url) ?: return false
        val g = m.groupValues
        if (g[6] != fileId) return false
        val octets = g.subList(1, 5).map { it.toInt() }
        val port = g[5].toInt()
        if (octets.any { it > 255 } || port < 1024 || port > 65535) return false
        return isPrivate(octets[0], octets[1])
    }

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
