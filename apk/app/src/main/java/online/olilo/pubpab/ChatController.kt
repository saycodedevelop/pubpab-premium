package online.olilo.pubpab

import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import online.olilo.pubpab.background.AlertFilter
import online.olilo.pubpab.net.ChatSocket
import online.olilo.pubpab.net.LanFetcher
import online.olilo.pubpab.net.LanSenderOutdated
import online.olilo.pubpab.net.LanServer
import online.olilo.pubpab.net.LanUnreachable
import online.olilo.pubpab.protocol.ChatMessage
import online.olilo.pubpab.protocol.ClientConfig
import online.olilo.pubpab.protocol.FileMessage
import online.olilo.pubpab.protocol.LanUrl
import online.olilo.pubpab.protocol.Peer
import online.olilo.pubpab.protocol.Protocol
import online.olilo.pubpab.protocol.ReportReason
import online.olilo.pubpab.protocol.RoomInfo
import online.olilo.pubpab.protocol.ServerMsg

enum class Connection { Connecting, Online, Offline }

data class ChatState(
    val connection: Connection = Connection.Connecting,
    val you: Peer? = null,
    val room: RoomInfo? = null,
    /** ห้องที่ขอเข้า (null = ห้องอัตโนมัติ) */
    val roomCode: String? = null,
    val peers: List<Peer> = emptyList(),
    val messages: List<ChatMessage> = emptyList(),
    val config: ClientConfig = ClientConfig.DEFAULT,
    /** เข้าห้องไม่ได้ (ห้องเต็ม / เดารหัสถี่เกิน) — หยุดต่อใหม่จนผู้ใช้เลือก */
    val fatal: UiText? = null,
    /** คนที่บล็อกไว้ (เครื่องนี้เท่านั้น) — ซ่อนข้อความและไม่เด้งแจ้งเตือน */
    val blocked: List<BlockedPeer> = emptyList(),
) {
    val blockedIds: Set<String> get() = blocked.mapTo(HashSet()) { it.id }
}

enum class TransferStatus { Connecting, Transferring, Done, Failed, Canceled }

/** การรับไฟล์ 1 ไฟล์ (key = file id) */
data class Incoming(
    val status: TransferStatus,
    val bytes: Long,
    val size: Long,
    /** ไบต์/วินาที */
    val speed: Long = 0,
    val error: UiText? = null,
    val uri: Uri? = null,
)

/** ไฟล์ที่เราแชร์อยู่ (key = file id) */
data class Outgoing(val active: Int, val completed: Int, val speed: Long)

/** ที่ส่งข้อความใหม่ไปเด้งแจ้งเตือน (background/Notifier) */
interface ChatAlerts {
    /** ข้อความจากคนอื่นที่มาตอนไม่ได้เปิดหน้าแอป */
    fun onNewMessages(messages: List<ChatMessage>, state: ChatState)

    /** เปิดหน้าแอปแล้ว — ลบแจ้งเตือนข้อความ */
    fun onSeen()
}

/**
 * สมองของแอป: ห้องแชท + ไฟล์ที่แชร์ + ไฟล์ที่กำลังรับ
 * อยู่ใน Application (หมุนจอ/สลับแอปไม่หาย) — ทุกอย่างวิ่งบน main thread ยกเว้นงานไฟล์
 */
class ChatController(private val app: Application, private val prefs: AppPrefs = AppPrefs(app)) {
    private val scope = MainScope()
    val identity = Identity(app)
    private val alertFilter = AlertFilter(prefs.lastAlertTs) { prefs.lastAlertTs = it }

    /** ตั้งโดย PubPabApplication */
    var alerts: ChatAlerts? = null

    /** ได้ข้อมูลจากห้อง (thread ของ OkHttp) — service ตั้งไว้กันเครื่องหลับก่อนเด้งแจ้งเตือน */
    var keepAwake: (() -> Unit)? = null

    /** หน้าแอปแสดงอยู่ (MainActivity onStart..onStop) — ไม่ต้องเด้งแจ้งเตือน */
    var uiVisible = false
        set(value) {
            field = value
            if (value) {
                alertFilter.seen(_state.value.messages)
                alerts?.onSeen()
            }
        }
    private val http = OkHttpClient()
    private val server = LanServer()
    private val fetcher = LanFetcher(http)

    private val _state = MutableStateFlow(ChatState(roomCode = identity.roomCode, blocked = prefs.blocked))
    val state: StateFlow<ChatState> = _state.asStateFlow()

    private val _incoming = MutableStateFlow<Map<String, Incoming>>(emptyMap())
    val incoming: StateFlow<Map<String, Incoming>> = _incoming.asStateFlow()

    private val _outgoing = MutableStateFlow<Map<String, Outgoing>>(emptyMap())
    val outgoing: StateFlow<Map<String, Outgoing>> = _outgoing.asStateFlow()

    /** ข้อความแจ้งเตือนสั้น ๆ (snackbar) — หน้าจอแปลงเป็นข้อความตามภาษาตอนแสดง */
    private val _notices = MutableSharedFlow<UiText>(extraBufferCapacity = 8)
    val notices: SharedFlow<UiText> = _notices.asSharedFlow()

    /** ข้อความที่แชร์มาจากแอปอื่น — ใส่รอในช่องพิมพ์ */
    val draft = MutableStateFlow("")

    private val jobs = mutableMapOf<String, Job>()
    private val pendingShares = mutableListOf<Uri>()
    private var outgoingWatcher: Job? = null
    private var running = false

    private val socket = ChatSocket(
        client = http,
        serverUrl = BuildConfig.SERVER_URL,
        userAgent = "PubPab-Android/${BuildConfig.VERSION_NAME}",
        scope = scope,
        hello = { Protocol.hello(identity.peerId, identity.name, identity.device) },
        onMessage = ::onServer,
        onConnected = { up -> if (!up) _state.update { it.copy(connection = if (it.fatal != null) Connection.Offline else Connection.Connecting) } },
        onFrame = { keepAwake?.invoke() },
    )

    /** เครือข่ายหลักล่าสุด (ไม่ล้างตอนหลุด — เทียบกับเครือข่ายใหม่ว่าสลับ Wi-Fi ไหม) */
    private var network: Network? = null

    init {
        server.onActivity = { scope.launch { watchOutgoing() } }
        runCatching {
            app.getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(n: Network) {
                    scope.launch { networkAvailable(n) }
                }
            })
        }
    }

    /**
     * เน็ตกลับมา → ต่อทันที, สลับไป Wi-Fi/เครือข่ายอื่น → เข้าห้องใหม่เลย
     * (ห้องอัตโนมัติจับกลุ่มตาม IP สาธารณะ — ย้าย Wi-Fi แล้วต้องเห็นคนใน Wi-Fi ใหม่ ไม่ต้องรอ ping หมดเวลา)
     */
    private fun networkAvailable(n: Network) {
        val changed = network != null && network != n
        network = n
        if (!running) return
        if (changed) {
            _state.update { it.copy(connection = Connection.Connecting) }
            socket.reconnect()
        } else {
            socket.wake()
        }
    }

    /** เปิดหน้าแอป — ต่อห้อง + เปิด server ไฟล์ (เรียกซ้ำได้) */
    fun start() {
        if (running) return socket.wake()
        running = true
        runCatching { server.start() }
        _state.update { it.copy(connection = Connection.Connecting) }
        socket.start(_state.value.roomCode)
    }

    /** ผู้ใช้ปิดหน้าแอป — ออกจากห้อง แต่ไฟล์ที่แชร์ยังโหลดต่อได้จนกว่าระบบจะปิดแอป */
    fun pause() {
        running = false
        socket.stop()
        _state.update { it.copy(connection = Connection.Offline) }
    }

    fun joinRoom(code: String?) {
        identity.roomCode = code
        _state.update { ChatState(roomCode = code, connection = Connection.Connecting, config = it.config, blocked = it.blocked) }
        running = true
        socket.start(code)
    }

    fun retry() = joinRoom(_state.value.roomCode)

    fun sendText(raw: String): Boolean {
        val text = raw.replace("\r\n", "\n").trim()
        if (text.isEmpty()) return false
        val max = _state.value.config.maxTextLength
        if (text.length > max) return notice(serverErrorText("too-long", max)).let { false }
        if (!socket.send(Protocol.chat(text))) return notice(uiText(R.string.notice_not_connected)).let { false }
        return true
    }

    fun rename(raw: String) {
        val name = raw.trim().take(_state.value.config.maxNameLength).ifEmpty { Identity.randomName(identity.locale) }
        identity.name = name
        socket.send(Protocol.rename(name))
    }

    /**
     * รายงานข้อความให้ทีมงานตรวจ — server ตอบ reported กลับมา (แสดงผลใน [onServer])
     * [alsoBlock] = บล็อกคนส่งด้วย (บล็อกเฉพาะตอนส่งรายงานได้ ไม่งั้นข้อความหายไปก่อนได้ลองใหม่)
     */
    fun report(message: ChatMessage, reason: ReportReason, alsoBlock: Boolean) {
        if (!socket.send(Protocol.report(message.id, reason))) return notice(uiText(R.string.notice_not_connected))
        if (alsoBlock) block(message.from, announce = false)
    }

    /** บล็อกคนนี้ในเครื่องนี้: ไม่เห็นข้อความ/ไฟล์ และไม่เด้งแจ้งเตือนจากคนนี้ (บล็อกตัวเองไม่ได้) */
    fun block(peer: Peer, announce: Boolean = true) {
        if (peer.id == _state.value.you?.id) return
        val list = BlockList.add(_state.value.blocked, BlockedPeer(peer.id, peer.name))
        prefs.blocked = list
        _state.update { it.copy(blocked = list) }
        if (announce) notice(uiText(R.string.notice_blocked, peer.name))
    }

    fun unblock(id: String) {
        val list = BlockList.remove(_state.value.blocked, id)
        prefs.blocked = list
        _state.update { it.copy(blocked = list) }
    }

    /** แชร์ไฟล์ให้ห้อง: เปิดให้โหลดผ่าน LAN แล้วประกาศลิงก์ */
    fun share(uris: List<Uri>) {
        if (uris.isEmpty()) return
        if (_state.value.connection != Connection.Online) {
            pendingShares += uris
            return notice(UiText.Plural(R.plurals.notice_share_pending, uris.size))
        }
        val ips = LanFetcher.localAddresses()
        if (ips.isEmpty()) return notice(uiText(R.string.notice_no_wifi))
        val port = runCatching { server.start() }.getOrElse { return notice(uiText(R.string.notice_share_unavailable)) }
        val untitled = app.localized().getString(R.string.file_untitled)
        scope.launch {
            uris.forEachIndexed { i, uri ->
                if (i > 0) delay(OFFER_GAP_MS) // server จำกัดความถี่ข้อความต่อคน
                val source = withContext(Dispatchers.IO) { runCatching { UriSource.from(app.contentResolver, uri, untitled) }.getOrNull() }
                if (source == null) return@forEachIndexed notice(uiText(R.string.notice_read_failed))
                val shared = server.share(source)
                // https ก่อน (แอป 0.7.0 ขึ้นไป) แล้ว http (หน้าเว็บ, แอปรุ่นเก่า)
                val urls = ips.map { LanUrl.buildHttps(it, port, shared.id, shared.key, server.fingerprint) } +
                    ips.map { LanUrl.build(it, port, shared.id, shared.key) }
                if (!socket.send(Protocol.fileOffer(shared.id, source.name, source.size, source.mime, urls))) {
                    server.unshare(shared.id)
                    notice(uiText(R.string.notice_send_failed, source.name))
                }
            }
            refreshOutgoing()
        }
    }

    /** ไฟล์นี้เราแชร์อยู่ในแอปตอนนี้ไหม (เปิดแอปใหม่แล้วจะหายไป) */
    fun isShared(fileId: String): Boolean = server[fileId] != null

    fun receive(message: FileMessage) {
        val f = message.file
        if (jobs[f.id]?.isActive == true || !message.receivableInApp) return
        _incoming.update { it + (f.id to Incoming(TransferStatus.Connecting, 0, f.size)) }
        jobs[f.id] = scope.launch {
            val target = try {
                withContext(Dispatchers.IO) { DownloadTarget.create(app.contentResolver, f.name, f.mime) }
            } catch (e: Exception) {
                return@launch setIncoming(f.id) { it.copy(status = TransferStatus.Failed, error = uiText(R.string.error_save_file)) }
            }
            val started = SystemClock.elapsedRealtime()
            var lastUi = 0L
            try {
                withContext(Dispatchers.IO) {
                    target.output().use { out ->
                        fetcher.fetch(f.id, f.lan, f.size, out) { bytes ->
                            val now = SystemClock.elapsedRealtime()
                            if (now - lastUi >= PROGRESS_MS) {
                                lastUi = now
                                setIncoming(f.id) { it.copy(status = TransferStatus.Transferring, bytes = bytes, speed = speed(bytes, started)) }
                            }
                        }
                    }
                    target.publish()
                }
                setIncoming(f.id) { it.copy(status = TransferStatus.Done, bytes = f.size, speed = speed(f.size, started), uri = target.uri) }
            } catch (e: CancellationException) {
                target.discard()
                setIncoming(f.id) { it.copy(status = TransferStatus.Canceled) }
                throw e
            } catch (e: Exception) {
                target.discard()
                val error = uiText(
                    when (e) {
                        is LanUnreachable -> R.string.error_lan_unreachable
                        is LanSenderOutdated -> R.string.file_sender_outdated
                        else -> R.string.error_lan_interrupted
                    },
                )
                setIncoming(f.id) { it.copy(status = TransferStatus.Failed, error = error) }
            }
        }
    }

    fun cancel(fileId: String) {
        jobs.remove(fileId)?.cancel()
    }

    val roomWebUrl: String get() = BuildConfig.SERVER_URL + (_state.value.roomCode?.let { "/r/$it" } ?: "/")

    private fun onServer(msg: ServerMsg) {
        when (msg) {
            is ServerMsg.Welcome -> {
                identity.peerId = msg.you.id
                _state.update {
                    it.copy(
                        connection = Connection.Online, you = msg.you, room = msg.room, peers = msg.peers,
                        messages = msg.history, config = msg.config, fatal = null,
                    )
                }
                // ข้อความที่มาระหว่างหลุด (เน็ตหลุด, เครื่องหลับ) — เด้งให้เห็นเหมือนข้อความใหม่
                val missed = alertFilter.onHistory(msg.history, msg.you.id, uiVisible, System.currentTimeMillis(), _state.value.blockedIds)
                if (missed.isNotEmpty()) alerts?.onNewMessages(missed, _state.value)
                if (pendingShares.isNotEmpty()) {
                    val uris = pendingShares.toList()
                    pendingShares.clear()
                    share(uris)
                }
            }
            is ServerMsg.PeerJoin -> _state.update { s -> s.copy(peers = s.peers.filter { it.id != msg.peer.id } + msg.peer) }
            is ServerMsg.PeerLeave -> _state.update { s -> s.copy(peers = s.peers.filter { it.id != msg.id }) }
            is ServerMsg.PeerUpdate -> _state.update { s ->
                s.copy(
                    peers = s.peers.map { if (it.id == msg.peer.id) msg.peer else it },
                    you = if (s.you?.id == msg.peer.id) msg.peer else s.you,
                )
            }
            is ServerMsg.Message -> {
                _state.update { s -> s.copy(messages = (s.messages + msg.message).takeLast(MAX_MESSAGES)) }
                val s = _state.value
                if (alertFilter.onMessage(msg.message, s.you?.id, uiVisible, s.blockedIds)) alerts?.onNewMessages(listOf(msg.message), s)
            }
            is ServerMsg.Reported -> notice(uiText(if (msg.ok) R.string.notice_report_sent else R.string.notice_report_failed))
            is ServerMsg.Error -> {
                val text = serverErrorText(msg.code, msg.limit)
                if (msg.code in Protocol.FATAL_ERRORS) {
                    socket.stop()
                    running = false
                    _state.update { it.copy(connection = Connection.Offline, fatal = text) }
                } else {
                    notice(text)
                }
            }
        }
    }

    /** อัปเดตความเร็วส่งทุกครึ่งวินาทีระหว่างมีคนโหลดจากเรา */
    private fun watchOutgoing() {
        if (outgoingWatcher?.isActive == true) return
        outgoingWatcher = scope.launch {
            val lastBytes = mutableMapOf<String, Long>()
            var lastAt = SystemClock.elapsedRealtime()
            do {
                val now = SystemClock.elapsedRealtime()
                val dt = (now - lastAt).coerceAtLeast(1)
                lastAt = now
                _outgoing.value = server.all().associate { s ->
                    val bytes = s.sentBytes.get()
                    val speed = (bytes - (lastBytes[s.id] ?: bytes)) * 1000 / dt
                    lastBytes[s.id] = bytes
                    s.id to Outgoing(s.active.get(), s.completed.get(), speed)
                }
                delay(500)
            } while (server.all().any { it.active.get() > 0 })
            refreshOutgoing()
        }
    }

    private fun refreshOutgoing() {
        _outgoing.value = server.all().associate { it.id to Outgoing(it.active.get(), it.completed.get(), 0) }
    }

    private fun setIncoming(fileId: String, change: (Incoming) -> Incoming) {
        _incoming.update { map -> map[fileId]?.let { map + (fileId to change(it)) } ?: map }
    }

    fun notice(text: UiText) {
        _notices.tryEmit(text)
    }

    private fun speed(bytes: Long, startedAt: Long): Long {
        val ms = SystemClock.elapsedRealtime() - startedAt
        return if (ms <= 0) 0 else bytes * 1000 / ms
    }

    companion object {
        private const val MAX_MESSAGES = 500
        private const val PROGRESS_MS = 200L
        private const val OFFER_GAP_MS = 220L
    }
}
