package online.olilo.pubpab

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.net.toUri
import online.olilo.pubpab.protocol.FileMessage
import online.olilo.pubpab.ui.ChatActions
import online.olilo.pubpab.ui.CONTACT_EMAIL
import online.olilo.pubpab.ui.ChatScreen
import online.olilo.pubpab.ui.PubPabTheme
import online.olilo.pubpab.ui.UpdateActions
import online.olilo.pubpab.update.Updater

class PubPabApplication : Application() {
    val controller: ChatController by lazy { ChatController(this) }

    /** อัปเดตตัวเองจาก GitHub (แอปจาก store: ไม่ทำอะไร) */
    val updater: Updater by lazy { Updater(this) }
}

class MainActivity : ComponentActivity(), ChatActions, UpdateActions {
    private val controller get() = (application as PubPabApplication).controller
    private val updater get() = (application as PubPabApplication).updater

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
        if (savedInstanceState == null) handleShare(intent)
        setContent {
            PubPabTheme {
                val state by controller.state.collectAsState()
                val incoming by controller.incoming.collectAsState()
                val outgoing by controller.outgoing.collectAsState()
                val draft by controller.draft.collectAsState()
                val update by updater.state.collectAsState()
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
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        controller.start() // กลับเข้าแอป → ต่อห้องใหม่ทันทีถ้าหลุดไป
        updater.launcher = { startActivity(it) } // หน้ายืนยันการติดตั้งของระบบที่ค้างไว้ตอนอยู่เบื้องหลัง
        updater.checkInBackground()
    }

    override fun onStop() {
        super.onStop()
        updater.launcher = null
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShare(intent)
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) controller.pause() // กดออกจากแอป = ออกจากห้อง (หมุนจอไม่นับ)
    }

    /** แชร์จากแอปอื่นมาที่ PubPab: ไฟล์ → ส่งเข้าห้อง, ข้อความ → ใส่รอในช่องพิมพ์ */
    private fun handleShare(intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_SEND -> {
                val uri = intent.streamExtra()
                if (uri != null) controller.share(listOf(uri))
                else intent.getStringExtra(Intent.EXTRA_TEXT)?.let { controller.draft.value = it }
            }
            Intent.ACTION_SEND_MULTIPLE -> controller.share(intent.streamListExtra())
        }
    }

    // --- ChatActions ---

    override fun sendText(text: String) = controller.sendText(text)

    override fun rename(name: String) = controller.rename(name)

    override fun joinRoom(code: String?) = controller.joinRoom(code)

    override fun retry() = controller.retry()

    override fun pickFiles() = picker.launch(arrayOf("*/*"))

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
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(controller.roomWebUrl)))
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
