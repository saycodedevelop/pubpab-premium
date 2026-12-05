package online.olilo.pubpab.net

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext

/**
 * กุญแจ + ใบรับรองที่เซ็นเองของ [LanServer] — ใช้ส่งไฟล์ในวง LAN แบบเข้ารหัส (https)
 *
 * ไม่มีใครรับรองใบนี้ คนโหลดเชื่อใบรับรองเพราะ [fingerprint] ตรงกับ c= ในลิงก์ ซึ่งมาทางห้องแชท (wss)
 * สร้างใหม่ทุกครั้งที่เปิดแอป และอยู่แค่ใน RAM (ไฟล์ที่แชร์ก็หายไปเมื่อปิดแอปอยู่แล้ว)
 */
class TlsIdentity private constructor(val certificate: X509Certificate, private val privateKey: PrivateKey) {
    /** SHA-256 ของใบรับรอง (DER) แบบ base64url ไม่มี = (43 ตัว) — ใส่เป็น c= ในลิงก์ */
    val fingerprint: String = fingerprint(certificate.encoded)

    /** สำหรับฝั่ง server (LanServer) */
    val context: SSLContext by lazy {
        val password = CharArray(24) { ALPHABET[random.nextInt(ALPHABET.length)] }
        val store = KeyStore.getInstance("PKCS12").apply {
            load(null, null)
            setKeyEntry("pubpab", privateKey, password, arrayOf(certificate))
        }
        val keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(store, password) }
        SSLContext.getInstance("TLS").apply { init(keys.keyManagers, null, random) }
    }

    companion object {
        private val random = SecureRandom()
        private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
        private const val DAY_MS = 24L * 60 * 60 * 1000

        /** กุญแจ EC P-256 ใหม่ + ใบรับรอง CN=PubPab อายุ 10 ปี (ย้อนหลัง 1 วันเผื่อนาฬิกาเครื่องอื่นช้า) */
        fun generate(now: Long = System.currentTimeMillis()): TlsIdentity {
            val keyPair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1"), random) }.generateKeyPair()
            val der = SelfSignedCert.build(keyPair, "PubPab", Date(now - DAY_MS), Date(now + 3650 * DAY_MS), random)
            val cert = CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(der)) as X509Certificate
            return TlsIdentity(cert, keyPair.private)
        }

        fun sha256(bytes: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(bytes)

        fun fingerprint(certificateDer: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(sha256(certificateDer))
    }
}

/**
 * ใบรับรอง X.509 v3 ที่เซ็นเองด้วย ECDSA P-256 / SHA-256 (ไม่มี extension) — เขียน DER เองไม่ต้องพึ่งไลบรารี
 * ต้องเป็น v3 เพราะ rustls/webpki ของแอปบนคอมไม่รับ v1
 */
internal object SelfSignedCert {
    private const val ECDSA_WITH_SHA256 = "1.2.840.10045.4.3.2"
    private const val COMMON_NAME = "2.5.4.3"

    fun build(keyPair: KeyPair, commonName: String, notBefore: Date, notAfter: Date, random: SecureRandom = SecureRandom()): ByteArray {
        val algorithm = Der.seq(Der.oid(ECDSA_WITH_SHA256))
        val name = Der.seq(Der.set(Der.seq(Der.oid(COMMON_NAME), Der.utf8(commonName))))
        val tbs = Der.seq(
            Der.explicit(0, Der.int(BigInteger.valueOf(2))), // v3
            Der.int(BigInteger(127, random).add(BigInteger.ONE)), // serial บวก ไม่เกิน 16 ไบต์
            algorithm,
            name, // issuer
            Der.seq(Der.time(notBefore), Der.time(notAfter)),
            name, // subject
            keyPair.public.encoded, // SubjectPublicKeyInfo (DER อยู่แล้ว)
        )
        val signature = Signature.getInstance("SHA256withECDSA").run {
            initSign(keyPair.private, random)
            update(tbs)
            sign()
        }
        return Der.seq(tbs, algorithm, Der.bitString(signature))
    }
}

/** DER เท่าที่ใบรับรองต้องใช้ */
internal object Der {
    fun tlv(tag: Int, body: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(body.size + 4)
        out.write(tag)
        val n = body.size
        when {
            n < 0x80 -> out.write(n)
            n < 0x100 -> {
                out.write(0x81)
                out.write(n)
            }
            n < 0x10000 -> {
                out.write(0x82)
                out.write(n shr 8)
                out.write(n and 0xFF)
            }
            else -> throw IllegalArgumentException("DER value too long")
        }
        out.write(body)
        return out.toByteArray()
    }

    private fun concat(parts: Array<out ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        parts.forEach(out::write)
        return out.toByteArray()
    }

    fun seq(vararg parts: ByteArray) = tlv(0x30, concat(parts))

    fun set(vararg parts: ByteArray) = tlv(0x31, concat(parts))

    fun int(value: BigInteger) = tlv(0x02, value.toByteArray())

    fun utf8(text: String) = tlv(0x0C, text.toByteArray(Charsets.UTF_8))

    fun bitString(bytes: ByteArray) = tlv(0x03, byteArrayOf(0) + bytes)

    fun explicit(number: Int, body: ByteArray) = tlv(0xA0 or number, body)

    fun oid(dotted: String): ByteArray {
        val arcs = dotted.split('.').map { it.toLong() }
        val out = ByteArrayOutputStream()
        out.write((arcs[0] * 40 + arcs[1]).toInt())
        for (arc in arcs.drop(2)) {
            val groups = ArrayList<Int>()
            var v = arc
            do {
                groups.add((v and 0x7F).toInt())
                v = v shr 7
            } while (v > 0)
            for (i in groups.indices.reversed()) out.write(if (i > 0) groups[i] or 0x80 else groups[i])
        }
        return tlv(0x06, out.toByteArray())
    }

    /** UTCTime ก่อนปี 2050, หลังจากนั้น GeneralizedTime (RFC 5280) */
    fun time(date: Date): ByteArray {
        val utc = TimeZone.getTimeZone("UTC")
        val year = SimpleDateFormat("yyyy", Locale.US).apply { timeZone = utc }.format(date).toInt()
        val utcTime = year in 1950..2049
        val text = SimpleDateFormat(if (utcTime) "yyMMddHHmmss'Z'" else "yyyyMMddHHmmss'Z'", Locale.US).apply { timeZone = utc }.format(date)
        return tlv(if (utcTime) 0x17 else 0x18, text.toByteArray(Charsets.US_ASCII))
    }
}
