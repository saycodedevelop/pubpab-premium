package online.olilo.pubpab.net

import android.annotation.SuppressLint
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import online.olilo.pubpab.protocol.LanUrl
import java.io.IOException
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.Certificate
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSession
import javax.net.ssl.X509TrustManager

/** ต่อเครื่องคนส่งไม่ได้สักลิงก์ (ข้อความที่ผู้ใช้เห็นอยู่ใน R.string.error_lan_unreachable) */
class LanUnreachable : IOException("sender unreachable over LAN")

/** คนส่งใช้แอปรุ่นเก่า (0.6.0 ลงไป) มีแต่ลิงก์ http — แอปนี้ไม่โหลดแบบไม่เข้ารหัส (R.string.file_sender_outdated) */
class LanSenderOutdated : IOException("sender only offers unencrypted LAN links")

/**
 * โหลดไฟล์จากแอป PubPab เครื่องอื่นในวง LAN — ผ่าน https เท่านั้น
 * เชื่อใบรับรองของคนส่งเมื่อ SHA-256 ตรงกับ c= ในลิงก์ (มาทางห้องแชท wss) ไม่ดูชื่อเครื่องเพราะลิงก์เป็น IP
 */
class LanFetcher(base: OkHttpClient) {
    private val client = base.newBuilder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()

    /**
     * ลองทุกลิงก์ https พร้อมกัน (คนส่งอาจมีหลาย IP) ใช้อันแรกที่ตอบ แล้วเขียนลง [out]
     * เช็กว่าได้ครบ [size] ไบต์พอดี — ไม่งั้น throw (ผู้เรียกต้องลบไฟล์ที่เขียนไม่ครบ)
     * มีแต่ลิงก์ http (คนส่งใช้แอปรุ่นเก่า) → [LanSenderOutdated] โดยไม่ต่อไปที่ไหน
     */
    suspend fun fetch(fileId: String, urls: List<String>, size: Long, out: OutputStream, onProgress: (Long) -> Unit) {
        val links = urls.mapNotNull { LanUrl.parse(it, fileId) }.take(LanUrl.MAX_URLS)
        if (links.isEmpty()) throw LanUnreachable()
        val secure = links.filter { it.secure }
        if (secure.isEmpty()) throw LanSenderOutdated()
        fetchFrom(secure.map { it.url }, size, out, onProgress)
    }

    /** ไม่ตรวจ IP — ให้เทสใช้กับ server บน 127.0.0.1 ได้ (แต่ยังต้องเป็น https ที่มี c=) */
    internal suspend fun fetchFrom(urls: List<String>, size: Long, out: OutputStream, onProgress: (Long) -> Unit) {
        val targets = urls.mapNotNull { url -> pinOf(url)?.let { url to it } }
        if (targets.isEmpty()) throw LanUnreachable()
        connect(targets).use { res ->
            val body = res.body ?: throw LanUnreachable()
            withContext(Dispatchers.IO) {
                body.byteStream().use { input ->
                    val buf = ByteArray(256 * 1024)
                    var total = 0L
                    while (true) {
                        ensureActive()
                        val n = runInterruptible { input.read(buf) }
                        if (n < 0) break
                        total += n
                        if (total > size) throw IOException("received more than $size bytes")
                        out.write(buf, 0, n)
                        onProgress(total)
                    }
                    if (total != size) throw IOException("LAN download ended at $total of $size bytes")
                }
            }
        }
    }

    private suspend fun connect(targets: List<Pair<String, ByteArray>>): Response = coroutineScope {
        val clients = HashMap<String, OkHttpClient>()
        val calls = targets.map { (url, pin) ->
            val pinned = clients.getOrPut(Base64.getEncoder().encodeToString(pin)) { pinnedClient(pin) }
            pinned.newCall(Request.Builder().url(url).build())
        }
        val winner = CompletableDeferred<Pair<Call, Response>>()
        val attempts = calls.map { call ->
            launch(Dispatchers.IO) {
                val res = try {
                    call.execute()
                } catch (_: IOException) {
                    return@launch // รวมถึงใบรับรองไม่ตรง pin
                }
                if (!res.isSuccessful || !winner.complete(call to res)) res.close()
            }
        }
        launch {
            attempts.joinAll()
            winner.completeExceptionally(LanUnreachable())
        }
        try {
            val (call, res) = winner.await()
            calls.forEach { if (it !== call) it.cancel() }
            res
        } catch (e: Throwable) {
            calls.forEach { it.cancel() }
            throw e
        }
    }

    /** client ที่เชื่อเฉพาะใบรับรองที่ SHA-256 ตรงกับ [pin] */
    private fun pinnedClient(pin: ByteArray): OkHttpClient {
        val trust = PinnedTrustManager(pin)
        val tls = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), SecureRandom()) }
        return client.newBuilder()
            .sslSocketFactory(tls.socketFactory, trust)
            // ลิงก์เป็น IP ไม่มีชื่อเครื่องให้ตรวจ — ตรวจใบรับรองกับ pin ซ้ำแทน
            .hostnameVerifier(PinnedHostnameVerifier(pin))
            .build()
    }

    companion object {
        private val PIN = Regex("^https://[^?]+\\?k=[A-Za-z0-9_-]+&c=([A-Za-z0-9_-]{43})$")

        /** pin (32 ไบต์) จากลิงก์ https — null = ไม่ใช่ https ที่มี c= */
        internal fun pinOf(url: String): ByteArray? {
            val c = PIN.matchEntire(url)?.groupValues?.get(1) ?: return null
            return runCatching { Base64.getUrlDecoder().decode(c) }.getOrNull()?.takeIf { it.size == 32 }
        }

        /** ใบรับรองนี้ตรงกับ pin ไหม (เทียบแบบเวลาคงที่) */
        internal fun matches(cert: Certificate?, pin: ByteArray): Boolean =
            cert != null && MessageDigest.isEqual(TlsIdentity.sha256(cert.encoded), pin)

        /**
         * IP ในวง LAN ของเครื่องนี้ สำหรับใส่ในลิงก์ — Wi-Fi ก่อน แล้ว hotspot
         * ไม่เอาเน็ตมือถือ (rmnet/ccmni) และ VPN (tun) แม้จะได้ 10.x
         */
        fun localAddresses(): List<String> {
            val interfaces = try {
                NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            } catch (_: Exception) {
                emptyList()
            }
            return interfaces
                .filter { runCatching { it.isUp && !it.isLoopback }.getOrDefault(false) }
                .filterNot { iface -> SKIP_PREFIXES.any { iface.name.startsWith(it) } }
                .sortedBy { iface -> PREFERRED_PREFIXES.indexOfFirst { iface.name.startsWith(it) }.let { if (it < 0) 99 else it } }
                .flatMap { it.inetAddresses.toList() }
                .filterIsInstance<Inet4Address>()
                .mapNotNull { it.hostAddress }
                .filter(LanUrl::isPrivateIPv4)
                .distinct()
                .take(LanUrl.MAX_ADDRESSES)
        }

        private val PREFERRED_PREFIXES = listOf("wlan", "eth", "swlan", "ap", "rndis")
        private val SKIP_PREFIXES = listOf("rmnet", "ccmni", "pdp", "v4-", "tun", "ppp", "dummy", "ipsec", "clat")
    }
}

/** เชื่อเฉพาะใบรับรองของคนส่งที่ SHA-256 ตรงกับ pin ในลิงก์ (ใบเซ็นเอง ไม่มีใครรับรอง) — ตั้งใจเขียนเอง ไม่ได้ปิดการตรวจ */
@SuppressLint("CustomX509TrustManager")
private class PinnedTrustManager(private val pin: ByteArray) : X509TrustManager {
    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        if (!LanFetcher.matches(chain?.firstOrNull(), pin)) throw CertificateException("certificate does not match the LAN link")
    }

    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        throw CertificateException("client certificates are not used")
    }

    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
}

/** ตรวจซ้ำหลัง handshake ว่าเป็นใบรับรองเดียวกับ pin (แทนการตรวจชื่อเครื่อง ซึ่งลิงก์ IP ไม่มี) */
private class PinnedHostnameVerifier(private val pin: ByteArray) : HostnameVerifier {
    override fun verify(hostname: String?, session: SSLSession?): Boolean =
        runCatching { LanFetcher.matches(session?.peerCertificates?.firstOrNull(), pin) }.getOrDefault(false)
}
