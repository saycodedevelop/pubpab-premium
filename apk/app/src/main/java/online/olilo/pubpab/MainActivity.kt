package online.olilo.pubpab

import android.Manifest
import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.net.toUri
import kotlinx.coroutines.flow.MutableStateFlow
import online.olilo.pubpab.background.Background
import online.olilo.pubpab.background.Notifier
import online.olilo.pubpab.protocol.ChatMessage
import online.olilo.pubpab.protocol.FileMessage
import online.olilo.pubpab.protocol.Peer
import online.olilo.pubpab.protocol.ReportReason
import online.olilo.pubpab.ui.ChatActions
import online.olilo.pubpab.ui.CONTACT_EMAIL
import online.olilo.pubpab.ui.PRIVACY_URL
import online.olilo.pubpab.ui.TERMS_URL
import online.olilo.pubpab.ui.ChatScreen
import online.olilo.pubpab.ui.PubPabTheme
import online.olilo.pubpab.ui.UpdateActions
import online.olilo.pubpab.update.Updater

class PubPabApplication : Application() {
    val prefs: AppPrefs by lazy { AppPrefs(this) }
    val notifier: Notifier by lazy { Notifier(this) }
    val controller: ChatController by lazy { ChatController(this, prefs).also { it.alerts = notifier } }

    /** ทำงานเบื้องหลัง: อยู่ในห้องต่อหลังปิดแอป + เด้งแจ้งเตือน */
    val background: Background by lazy { Background(this) }

    /** สิ่งที่รอให้กดยอมรับข้อกำหนดก่อน (null = ไม่ได้ถาม) — อยู่ที่นี่ หมุนจอแล้วหน้าต่างยังอยู่ */
    val termsPending = MutableStateFlow<PendingAction?>(null)

    /** อัปเดต: แอปจาก GitHub อัปเดตตัวเอง, จาก Google Play ให้ Play อัปเดต, จาก F-Droid ไม่ทำอะไร (F-Droid อัปเดตให้) */
    val updater: Updater by lazy { Updater(this) }

    override fun onCreate() {
        super.onCreate()
        notifier.createChannels()
    }
}

class MainActivity : ComponentActivity(), ChatActions, UpdateActions {
    private val app get() = application as PubPabApplication
    private val controller get() = app.controller
    private val updater get() = app.updater
    private val background get() = app.background

    /** สิทธิ์เด้งแจ้งเตือน (Android 13+) — ถามครั้งแรกที่เปิดแอป หรือตอนกด "เปิดการแจ้งเตือน" */
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        background.refresh()
        background.start() // อนุญาตแล้ว → แจ้งเตือนของการทำงานเบื้องหลังขึ้นทันที
    }

    private val picker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        controller.share(uris)
    }

    /** กลับมาจากหน้า "ติดตั้งแอปที่ไม่รู้จัก" ของระบบ — อนุญาตแล้วอัปเดตต่อเลย */
    private val allowInstall = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (updater.installPermissionIntent() == null) updater.install()
        else updater.fail(uiText(R.string.update_allow_install))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        controller.start()
        if (savedInstanceState == null) {
            handleShare(intent)
            if (Build.VERSION.SDK_INT >= 33 && !app.prefs.askedNotifications && !notificationsGranted()) {
                app.prefs.askedNotifications = true
                askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        setContent {
            PubPabTheme {
                val state by controller.state.collectAsState()
                val incoming by controller.incoming.collectAsState()
                val outgoing by controller.outgoing.collectAsState()
                val draft by controller.draft.collectAsState()
                val update by updater.state.collectAsState()
                val backgroundState by background.state.collectAsState()
                val termsPending by app.termsPending.collectAsState()
                // ระหว่างรับ/ส่งไฟล์ อย่าให้จอดับ (Wi-Fi ช้าลงหรือหลุดตอนจอดับ)
                val busy = incoming.values.any { it.status == TransferStatus.Connecting || it.status == TransferStatus.Transferring } ||
                    outgoing.values.any { it.active > 0 }
                LaunchedEffect(busy) {
                    if (busy) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                ChatScreen(
                    state = state,
                    incoming = incoming,
                    outgoing = outgoing,
                    draft = draft,
                    onDraft = { controller.draft.value = it },
                    notices = controller.notices,
                    actions = this,
                    update = update,
                    updates = this.takeIf { updater.supported },
                    background = backgroundState,
                    askTerms = termsPending != null,
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        controller.uiVisible = true // ลบแจ้งเตือนข้อความ — เห็นในแอปแล้ว
        controller.start() // กลับเข้าแอป → ต่อห้องใหม่ทันทีถ้าหลุดไป
        background.refresh() // อาจเพิ่งกลับมาจากหน้าตั้งค่าการแจ้งเตือนของระบบ
        background.start()
        updater.attach(this) // หน้ายืนยันการติดตั้งที่ค้างไว้ตอนอยู่เบื้องหลัง / หน้าอัปเดตของ Play
        updater.checkInBackground()
    }

    override fun onStop() {
        super.onStop()
        updater.detach()
        if (!isChangingConfigurations) controller.uiVisible = false
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShare(intent)
    }

    override fun onDestroy() {
        super.onDestroy()
        // กดออกจากแอป = ออกจากห้อง (หมุนจอไม่นับ) — ยกเว้นเปิดทำงานเบื้องหลังไว้ RoomService อยู่ในห้องต่อ
        if (isFinishing && !app.prefs.background) controller.pause()
    }

    /** แชร์จากแอปอื่นมาที่ PubPab: ไฟล์ → ส่งเข้าห้อง, ข้อความ → ใส่รอในช่องพิมพ์ (ยังไม่ส่ง ไม่ต้องถามข้อกำหนด) */
    private fun handleShare(intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_SEND -> {
                val uri = intent.streamExtra()
                if (uri != null) shareFiles(listOf(uri))
                else intent.getStringExtra(Intent.EXTRA_TEXT)?.let { controller.draft.value = it }
            }
            Intent.ACTION_SEND_MULTIPLE -> shareFiles(intent.streamListExtra())
        }
    }

    private fun shareFiles(uris: List<Uri>) {
        if (uris.isNotEmpty() && !askTerms(PendingAction.Share(uris))) controller.share(uris)
    }

    /** ยังไม่เคยยอมรับข้อกำหนด (เวอร์ชันนี้) → เก็บ [action] ไว้แล้วเปิดหน้าต่างถาม คืนค่า true = ต้องรอ */
    private fun askTerms(action: PendingAction): Boolean {
        if (Terms.accepted(app.prefs.termsAccepted)) return false
        app.termsPending.value = action
        return true
    }

    // --- ChatActions ---

    /** ต้องถามข้อกำหนดก่อน → คืน false ให้ข้อความค้างในช่องพิมพ์ (กดยอมรับแล้วส่งและล้างช่องให้) */
    override fun sendText(text: String) = !askTerms(PendingAction.SendText(text)) && controller.sendText(text)

    override fun rename(name: String) {
        if (!askTerms(PendingAction.Rename(name))) controller.rename(name)
    }

    override fun joinRoom(code: String?) = controller.joinRoom(code)

    override fun retry() = controller.retry()

    override fun pickFiles() {
        if (!askTerms(PendingAction.PickFiles)) picker.launch(arrayOf("*/*"))
    }

    override fun acceptTerms() {
        val pending = app.termsPending.value
        app.termsPending.value = null
        app.prefs.termsAccepted = Terms.VERSION
        when (pending) {
            is PendingAction.SendText -> if (controller.sendText(pending.text)) controller.draft.value = ""
            PendingAction.PickFiles -> picker.launch(arrayOf("*/*"))
            is PendingAction.Share -> controller.share(pending.uris)
            is PendingAction.Rename -> controller.rename(pending.name)
            null -> Unit
        }
    }

    /** "ไว้ก่อน": ไม่ทำสิ่งที่ค้างไว้ (ข้อความยังอยู่ในช่องพิมพ์ ไฟล์ที่แชร์มาถูกทิ้ง) */
    override fun declineTerms() {
        app.termsPending.value = null
    }

    override fun receive(message: FileMessage) = controller.receive(message)

    override fun cancel(fileId: String) = controller.cancel(fileId)

    override fun isShared(fileId: String) = controller.isShared(fileId)

    override fun open(uri: Uri, mime: String) {
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime.ifBlank { "*/*" })
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            startActivity(view)
        } catch (_: ActivityNotFoundException) {
            controller.notice(uiText(R.string.notice_no_app_to_open))
        }
    }

    override fun openWeb() {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, controller.roomWebUrl.toUri()))
        } catch (_: ActivityNotFoundException) {
            controller.notice(uiText(R.string.notice_no_browser))
        }
    }

    override fun contactEmail() {
        try {
            startActivity(Intent(Intent.ACTION_SENDTO, "mailto:$CONTACT_EMAIL".toUri()))
        } catch (_: ActivityNotFoundException) {
            // ไม่มีแอปอีเมล → คัดลอกที่อยู่ไว้ให้ไปวางในแอปอื่นเอง
            getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("email", CONTACT_EMAIL))
            controller.notice(uiText(R.string.about_email_copied))
        }
    }

    override fun openPrivacy() = openPolicy(PRIVACY_URL)

    override fun openTerms() = openPolicy(TERMS_URL)

    /** หน้านโยบาย/ข้อกำหนดมีภาษาอังกฤษ (บน) กับไทย (#th) — ภาษาอื่นอ่านภาษาอังกฤษ */
    private fun openPolicy(url: String) {
        try {
            val thai = resources.configuration.locales[0].language == "th"
            startActivity(Intent(Intent.ACTION_VIEW, (if (thai) "$url#th" else url).toUri()))
        } catch (_: ActivityNotFoundException) {
            controller.notice(uiText(R.string.notice_no_browser))
        }
    }

    override fun copyText(text: String) {
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("message", text))
        // Android 13 ขึ้นไประบบขึ้นแถบ "คัดลอกแล้ว" ให้เอง
        if (Build.VERSION.SDK_INT < 33) controller.notice(uiText(R.string.notice_copied))
    }

    override fun report(message: ChatMessage, reason: ReportReason, alsoBlock: Boolean) = controller.report(message, reason, alsoBlock)

    override fun block(peer: Peer) = controller.block(peer)

    override fun unblock(id: String) = controller.unblock(id)

    // --- UpdateActions ---

    override fun checkUpdate() = updater.checkNow()

    override fun installUpdate() {
        val allow = updater.installPermissionIntent()
        if (allow == null) {
            updater.install()
            return
        }
        try {
            allowInstall.launch(allow)
        } catch (_: ActivityNotFoundException) {
            updater.fail(uiText(R.string.update_allow_install))
        }
    }

    override fun showUpdate() = updater.show()

    override fun hideUpdate() = updater.hide()

    override fun dismissUpdate() = updater.dismiss()

    override fun setBackground(on: Boolean) = background.setEnabled(on)

    override fun allowNotifications() {
        // ยังไม่เคยถาม / ผู้ใช้ปฏิเสธครั้งเดียว → ถามในแอป, ปฏิเสธถาวรหรือปิดในระบบ → หน้าตั้งค่าการแจ้งเตือนของแอป
        if (Build.VERSION.SDK_INT >= 33 && !notificationsGranted() &&
            (!app.prefs.askedNotifications || shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))
        ) {
            app.prefs.askedNotifications = true
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        try {
            startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
        } catch (_: ActivityNotFoundException) {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri()))
        }
    }

    private fun notificationsGranted() =
        Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    override fun shareRoomLink() {
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, getString(R.string.share_room_text, controller.roomWebUrl))
        startActivity(Intent.createChooser(send, getString(R.string.share_room_title)))
    }
}

private fun Intent.streamExtra(): Uri? =
    if (Build.VERSION.SDK_INT >= 33) getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
    else @Suppress("DEPRECATION") getParcelableExtra(Intent.EXTRA_STREAM)

private fun Intent.streamListExtra(): List<Uri> =
    (if (Build.VERSION.SDK_INT >= 33) getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
    else @Suppress("DEPRECATION") getParcelableArrayListExtra(Intent.EXTRA_STREAM)).orEmpty()
