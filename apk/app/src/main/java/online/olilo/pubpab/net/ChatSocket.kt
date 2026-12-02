package online.olilo.pubpab.net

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
) {
    private var ws: WebSocket? = null
    private var generation = 0
    private var retry = 0
    private var stopped = true
    private var roomCode: String? = null
    private var reconnect: Job? = null
    private var pinger: Job? = null
    private var lastPong = 0L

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
                    onMain(gen) { lastPong = System.currentTimeMillis() }
                    return
                }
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

    /** ping เป็นข้อความ "ping" แบบเว็บ — ถ้าเงียบเกิน 2 รอบถือว่าหลุด (Wi-Fi สลับ ฯลฯ) */
    private fun startPinger(gen: Int, socket: WebSocket) {
        pinger?.cancel()
        lastPong = System.currentTimeMillis()
        pinger = scope.launch {
            while (isActive && gen == generation) {
                delay(PING_INTERVAL_MS)
                if (System.currentTimeMillis() - lastPong > PING_INTERVAL_MS * 2 + 5_000) {
                    socket.cancel() // → onFailure → ต่อใหม่
                    return@launch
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
    }
}
