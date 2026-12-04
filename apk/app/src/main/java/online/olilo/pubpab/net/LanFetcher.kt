package online.olilo.pubpab.net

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
import java.util.concurrent.TimeUnit

/** ต่อเครื่องคนส่งไม่ได้สักลิงก์ (ข้อความที่ผู้ใช้เห็นอยู่ใน R.string.error_lan_unreachable) */
class LanUnreachable : IOException("sender unreachable over LAN")

/** โหลดไฟล์จากแอป PubPab เครื่องอื่นในวง LAN */
class LanFetcher(base: OkHttpClient) {
    private val client = base.newBuilder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()

    /**
     * ลองทุกลิงก์พร้อมกัน (คนส่งอาจมีหลาย IP) ใช้อันแรกที่ตอบ แล้วเขียนลง [out]
     * เช็กว่าได้ครบ [size] ไบต์พอดี — ไม่งั้น throw (ผู้เรียกต้องลบไฟล์ที่เขียนไม่ครบ)
     */
    suspend fun fetch(fileId: String, urls: List<String>, size: Long, out: OutputStream, onProgress: (Long) -> Unit) {
        val valid = urls.filter { LanUrl.isValid(it, fileId) }.take(LanUrl.MAX_URLS)
        if (valid.isEmpty()) throw LanUnreachable()
        fetchFrom(valid, size, out, onProgress)
    }

    /** ไม่ตรวจลิงก์ — ให้เทสใช้กับ server บน 127.0.0.1 ได้ */
    internal suspend fun fetchFrom(urls: List<String>, size: Long, out: OutputStream, onProgress: (Long) -> Unit) {
        connect(urls).use { res ->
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

    private suspend fun connect(urls: List<String>): Response = coroutineScope {
        val calls = urls.map { client.newCall(Request.Builder().url(it).build()) }
        val winner = CompletableDeferred<Pair<Call, Response>>()
        val attempts = calls.map { call ->
            launch(Dispatchers.IO) {
                val res = try {
                    call.execute()
                } catch (_: IOException) {
                    return@launch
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

    companion object {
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
                .take(LanUrl.MAX_URLS)
        }

        private val PREFERRED_PREFIXES = listOf("wlan", "eth", "swlan", "ap", "rndis")
        private val SKIP_PREFIXES = listOf("rmnet", "ccmni", "pdp", "v4-", "tun", "ppp", "dummy", "ipsec", "clat")
    }
}
