package online.olilo.pubpab.net

import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import online.olilo.pubpab.protocol.Protocol
import online.olilo.pubpab.protocol.ServerMsg

/**
 * WebSocket เข้าห้องแชท — ต่อใหม่ให้เองเมื่อหลุด (เหมือน client/src/lib/socket.ts ของเว็บ)
 * callback ทุกตัวถูกเรียกใน [scope] (main thread ของแอป)
 */
class ChatSocket(
    private val client: OkHttpClient,
    private val serverUrl: String,
    private val userAgent: String,
    private val scope: CoroutineScope,
    private val hello: () -> String,
    private val onMessage: (ServerMsg) -> Unit,
    private val onConnected: (Boolean) -> Unit,
    /** ได้ข้อมูลจาก server (เรียกบน thread ของ OkHttp ก่อนส่งต่อ) — ไว้กันเครื่องหลับก่อนเด้งแจ้งเตือน */
    private val onFrame: () -> Unit = {},
    /** เวลาที่ไม่นับช่วงเครื่องหลับ (เทสเปลี่ยนได้) */
    private val uptime: () -> Long = SystemClock::uptimeMillis,
) {
    private var ws: WebSocket? = null
    private var generation = 0
    private var retry = 0
    private var stopped = true
    private var roomCode: String? = null
    private var reconnect: Job? = null
    private var pinger: Job? = null
    private var awaitingPong = false
    private var pingSentAt = 0L

    val isOpen: Boolean get() = ws != null && !stopped

    /** roomCode = ห้องรหัส 6 หลัก, null = ห้องอัตโนมัติ */
    fun start(roomCode: String?) {
        stop()
        this.roomCode = roomCode
        stopped = false
        retry = 0
        open()
    }

    fun stop() {
        stopped = true
        generation++
        reconnect?.cancel()
        pinger?.cancel()
        ws?.close(1000, null)
        ws = null
    }

    fun send(text: String): Boolean = ws?.send(text) ?: false

    /** เปลี่ยนเครือข่าย (สลับ Wi-Fi) → ทิ้งการเชื่อมต่อเดิมแล้วเข้าห้องใหม่ทันที (ห้องอัตโนมัติขึ้นกับ IP) */
    fun reconnect() {
        if (!stopped) start(roomCode)
    }

    /** กลับเข้าแอป / เน็ตกลับมา → ต่อทันทีไม่ต้องรอ backoff */
    fun wake() {
        if (stopped || ws != null) return
        reconnect?.cancel()
        retry = 0
        open()
    }

    private fun open() {
        val gen = ++generation
        val query = roomCode?.let { "?room=$it" }.orEmpty()
        val request = Request.Builder().url("$serverUrl/ws$query").header("User-Agent", userAgent).build()
        ws = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) = onMain(gen) {
                retry = 0
                webSocket.send(hello())
                startPinger(gen, webSocket)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (text == Protocol.PONG) {
                    onMain(gen) { awaitingPong = false }
                    return
                }
                onFrame()
                val msg = Protocol.parse(text) ?: return
                onMain(gen) {
                    if (msg is ServerMsg.Welcome) onConnected(true)
                    onMessage(msg)
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = dropped(gen)

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = dropped(gen)
        })
    }

    /**
     * ping เป็นข้อความ "ping" แบบเว็บ — ping รอบก่อนยังไม่ได้ pong ภายใน [PONG_TIMEOUT_MS] ถือว่าหลุด (Wi-Fi สลับ ฯลฯ)
     * นับเวลาแบบไม่รวมช่วงเครื่องหลับ: จอดับนาน ๆ ตอนทำงานเบื้องหลัง ตื่นมาแล้วไม่ต้องตัดสายทิ้งทั้งที่ยังต่ออยู่
     */
    private fun startPinger(gen: Int, socket: WebSocket) {
        pinger?.cancel()
        awaitingPong = false
        pinger = scope.launch {
            while (isActive && gen == generation) {
                delay(PING_INTERVAL_MS)
                if (awaitingPong && uptime() - pingSentAt > PONG_TIMEOUT_MS) {
                    socket.cancel() // → onFailure → ต่อใหม่
                    return@launch
                }
                if (!awaitingPong) {
                    awaitingPong = true
                    pingSentAt = uptime()
                }
                socket.send(Protocol.PING)
            }
        }
    }

    private fun dropped(gen: Int) = onMain(gen) {
        ws = null
        pinger?.cancel()
        onConnected(false)
        if (stopped) return@onMain
        val wait = minOf(10_000L, 500L shl retry)
        retry = minOf(retry + 1, 5)
        reconnect = scope.launch {
            delay(wait)
            if (gen == generation && !stopped) open()
        }
    }

    /** ข้าม event จาก socket เก่าที่ถูกแทนที่ไปแล้ว */
    private fun onMain(gen: Int, block: () -> Unit) {
        scope.launch { if (gen == generation) block() }
    }

    companion object {
        private const val PING_INTERVAL_MS = 25_000L
        private const val PONG_TIMEOUT_MS = PING_INTERVAL_MS * 2 + 5_000
    }
}
