package online.olilo.pubpab.net

import online.olilo.pubpab.protocol.randomId
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.SequenceInputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.Semaphore
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * HTTP server เล็ก ๆ ในแอป ให้เครื่องอื่นในวง Wi-Fi โหลดไฟล์ตรงจากเครื่องนี้ (เร็วเต็ม Wi-Fi)
 *
 * - โหลดได้เฉพาะไฟล์ที่แชร์ไว้ ผ่าน /f/<id>?k=<key> (key สุ่ม 24 ตัว เดาไม่ได้)
 * - port เดียวรับทั้ง https (แอป PubPab 0.7.0 ขึ้นไป — ดู [TlsIdentity]) และ http (หน้าเว็บ, แอปรุ่นเก่า)
 *   ดูจากไบต์แรก: 0x16 = เริ่ม TLS handshake
 * - ใส่ CORS + Private Network Access ให้หน้าเว็บ PubPab (https) บน Chrome/Edge เรียกได้
 *   หน้าเว็บใช้ fetch(url, { targetAddressSpace: "local" }) แล้ว browser ถามผู้ใช้ก่อน
 * - รองรับ Range (โหลดต่อ/แบ่งส่วนได้)
 */
class LanServer(private val bindAddress: InetAddress? = null) {

    /** ที่มาของไฟล์ — แอปจริงอ่านจาก content:// ส่วนเทสใช้ ByteArray */
    interface Source {
        val name: String
        val size: Long
        val mime: String

        /** เปิดอ่านเริ่มที่ offset */
        fun open(offset: Long): InputStream
    }

    class Shared internal constructor(val id: String, val key: String, val source: Source) {
        /** กำลังโหลดอยู่กี่การเชื่อมต่อ */
        val active = AtomicInteger()

        /** โหลดครบกี่ครั้ง */
        val completed = AtomicInteger()

        /** ไบต์ที่ส่งออกไปแล้วทั้งหมด (ใช้คิดความเร็ว) */
        val sentBytes = AtomicLong()
    }

    private val files = ConcurrentHashMap<String, Shared>()
    private val pool = Executors.newCachedThreadPool { r -> Thread(r, "pubpab-lan").apply { isDaemon = true } }
    private val slots = Semaphore(MAX_CONNECTIONS)

    @Volatile private var server: ServerSocket? = null

    @Volatile private var identity: TlsIdentity? = null

    /** pin ของใบรับรอง (c= ในลิงก์ https) — มีหลัง [start] */
    val fingerprint: String get() = checkNotNull(identity) { "LanServer not started" }.fingerprint

    /** port ที่เปิดอยู่ (0 = ยังไม่เปิด) */
    @Volatile var port: Int = 0
        private set

    /** เรียกจาก thread ของ server ทุกครั้งที่มีคนเริ่ม/เลิกโหลด */
    @Volatile var onActivity: (() -> Unit)? = null

    /** ลอง port ประจำก่อน (จำง่ายเวลาดูปัญหา) ไม่ว่างค่อยให้ระบบเลือก */
    @Synchronized
    fun start(preferredPort: Int = DEFAULT_PORT): Int {
        server?.let { return port }
        if (identity == null) identity = TlsIdentity.generate() // ครั้งเดียวต่อการเปิดแอป
        val ss = ServerSocket()
        ss.reuseAddress = true
        try {
            ss.bind(InetSocketAddress(bindAddress, preferredPort), 64)
        } catch (_: IOException) {
            ss.bind(InetSocketAddress(bindAddress, 0), 64)
        }
        server = ss
        port = ss.localPort
        Thread({ acceptLoop(ss) }, "pubpab-lan-accept").apply { isDaemon = true }.start()
        return port
    }

    @Synchronized
    fun stop() {
        server?.close()
        server = null
        port = 0
    }

    fun share(source: Source): Shared {
        val shared = Shared(id = randomId(12), key = randomId(24), source = source)
        files[shared.id] = shared
        return shared
    }

    fun unshare(id: String) {
        files.remove(id)
    }

    operator fun get(id: String): Shared? = files[id]

    fun all(): Collection<Shared> = files.values

    private fun acceptLoop(ss: ServerSocket) {
        while (!ss.isClosed) {
            val socket = try {
                ss.accept()
            } catch (_: IOException) {
                break
            }
            if (!slots.tryAcquire()) {
                socket.close() // เต็ม — กันเครื่องอื่นเปิดค้างจนแอปหมดแรง
                continue
            }
            pool.execute {
                try {
                    handle(socket)
                } finally {
                    slots.release()
                }
            }
        }
    }

    private fun handle(socket: Socket) {
        socket.use { raw ->
            try {
                raw.soTimeout = READ_TIMEOUT_MS
                raw.sendBufferSize = 1 shl 20
                val input = raw.getInputStream()
                val first = input.read()
                if (first < 0) return
                // ไบต์ที่อ่านไปแล้วต้องป้อนคืน ไม่ว่าจะเป็น TLS หรือ http
                val replayed = SequenceInputStream(ByteArrayInputStream(byteArrayOf(first.toByte())), input)
                if (first == TLS_HANDSHAKE) {
                    val engine = checkNotNull(identity).context.createSSLEngine()
                    TlsServerStream(engine, replayed, raw.getOutputStream()).use { tls ->
                        tls.handshake()
                        serve(tls.input, tls.output)
                    }
                } else {
                    serve(replayed, raw.getOutputStream())
                }
            } catch (_: SocketException) {
                // อีกฝั่งกดยกเลิก / Wi-Fi หลุด
            } catch (_: IOException) {
                // รวมถึง TLS handshake ไม่ผ่าน (เช่น pin ไม่ตรง)
            } catch (_: RuntimeException) {
                // เครื่องอื่นส่งของแปลก ๆ มา — ไม่ให้แอปล่ม
            }
        }
    }

    private fun serve(input: InputStream, output: OutputStream) {
        val req = HttpRequest.read(BufferedInputStream(input)) ?: return
        val out = BufferedOutputStream(output, BUFFER)
        respond(req, out)
        out.flush()
    }

    private fun respond(req: HttpRequest, out: OutputStream) {
        if (req.method == "OPTIONS") {
            // preflight ของ Private Network Access (Chrome รุ่นที่ยังถามผ่าน preflight)
            return writeHead(
                out, 204, "No Content",
                CORS + mapOf(
                    "Access-Control-Allow-Methods" to "GET, HEAD, OPTIONS",
                    "Access-Control-Allow-Headers" to "Range",
                    "Access-Control-Allow-Private-Network" to "true",
                    "Access-Control-Max-Age" to "600",
                    "Content-Length" to "0",
                ),
            )
        }
        if (req.method != "GET" && req.method != "HEAD") return writeText(out, 405, "Method Not Allowed")

        val id = FILE_PATH.matchEntire(req.path)?.groupValues?.get(1)
        val shared = id?.let { files[it] }
        val key = req.query["k"]
        // ไม่บอกว่ามี id นี้ไหม ถ้า key ผิด
        if (shared == null || key == null || !sameKey(key, shared.key)) return writeText(out, 404, "Not Found")

        val size = shared.source.size
        val range = ByteRange.parse(req.header("range"), size)
        val headers = CORS + mapOf(
            "Content-Type" to shared.source.mime,
            "Content-Disposition" to "attachment; filename*=UTF-8''${encode(shared.source.name)}",
            "Accept-Ranges" to "bytes",
            "Cache-Control" to "no-store",
        )
        val (first, length) = when (range) {
            ByteRange.Full -> {
                writeHead(out, 200, "OK", headers + ("Content-Length" to size.toString()))
                0L to size
            }
            is ByteRange.Part -> {
                writeHead(
                    out, 206, "Partial Content",
                    headers + mapOf("Content-Length" to range.length.toString(), "Content-Range" to "bytes ${range.first}-${range.last}/$size"),
                )
                range.first to range.length
            }
            ByteRange.Unsatisfiable -> {
                return writeHead(out, 416, "Range Not Satisfiable", CORS + mapOf("Content-Range" to "bytes */$size", "Content-Length" to "0"))
            }
        }
        if (req.method == "HEAD") return

        shared.active.incrementAndGet()
        onActivity?.invoke()
        var sent = 0L
        try {
            shared.source.open(first).use { input ->
                val buf = ByteArray(BUFFER)
                while (sent < length) {
                    val n = input.read(buf, 0, minOf(buf.size.toLong(), length - sent).toInt())
                    if (n < 0) break
                    out.write(buf, 0, n)
                    sent += n
                    shared.sentBytes.addAndGet(n.toLong())
                }
            }
            out.flush()
            if (sent == length && first + length == size) shared.completed.incrementAndGet()
        } finally {
            shared.active.decrementAndGet()
            onActivity?.invoke()
        }
    }

    private fun writeText(out: OutputStream, status: Int, text: String) {
        val body = text.toByteArray()
        writeHead(out, status, text, CORS + mapOf("Content-Type" to "text/plain; charset=utf-8", "Content-Length" to body.size.toString()))
        out.write(body)
    }

    private fun writeHead(out: OutputStream, status: Int, reason: String, headers: Map<String, String>) {
        val head = buildString {
            append("HTTP/1.1 ").append(status).append(' ').append(reason).append("\r\n")
            for ((k, v) in headers) append(k).append(": ").append(v).append("\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(head.toByteArray(Charsets.ISO_8859_1))
    }

    companion object {
        const val DEFAULT_PORT = 47823
        private const val MAX_CONNECTIONS = 32
        private const val READ_TIMEOUT_MS = 30_000
        private const val BUFFER = 256 * 1024

        /** ไบต์แรกของ TLS record แบบ handshake */
        private const val TLS_HANDSHAKE = 0x16
        private val FILE_PATH = Regex("^/f/([A-Za-z0-9_-]{8,32})$")

        private val CORS = mapOf(
            "Access-Control-Allow-Origin" to "*",
            "Access-Control-Expose-Headers" to "Content-Length, Content-Range, Content-Disposition",
        )

        private fun sameKey(a: String, b: String) = MessageDigest.isEqual(a.toByteArray(), b.toByteArray())

        /** ชื่อไฟล์ภาษาไทยใน Content-Disposition (RFC 5987) */
        fun encode(name: String): String = URLEncoder.encode(name, "UTF-8").replace("+", "%20")
    }
}
