package online.olilo.pubpab.background

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import online.olilo.pubpab.BuildConfig
import online.olilo.pubpab.PubPabApplication

/** สิ่งที่หน้าตั้งค่าแสดง */
data class BackgroundState(
    /** อยู่ในห้องต่อตอนปิดแอป + เปิดเองหลังเปิดเครื่อง */
    val enabled: Boolean = true,
    /** ผู้ใช้อนุญาตให้เด้งแจ้งเตือน */
    val notifications: Boolean = true,
)

/** เปิด/ปิดการทำงานเบื้องหลัง ([RoomService]) ตามค่าตั้งค่า */
class Background(private val app: PubPabApplication) {
    private val _state = MutableStateFlow(read())
    val state: StateFlow<BackgroundState> = _state.asStateFlow()

    private fun read() = BackgroundState(app.prefs.background, app.notifier.enabled)

    /** อ่านค่าใหม่ (กลับมาจากหน้าตั้งค่าการแจ้งเตือนของระบบ ฯลฯ) */
    fun refresh() {
        _state.value = read()
    }

    // stopService หยุดตามชื่อ service ใน Intent ไม่ใช่ตามตัว Intent — สร้างใหม่ได้
    @SuppressLint("ImplicitSamInstance")
    fun setEnabled(on: Boolean) {
        app.prefs.background = on
        refresh()
        if (on) start() else app.stopService(Intent(app, RoomService::class.java))
    }

    /** เปิดหน้าแอป / เปิดเครื่อง / อัปเดตเสร็จ — เริ่ม service ถ้าเปิดทำงานเบื้องหลังไว้ */
    fun start() {
        if (!app.prefs.background) return
        try {
            ContextCompat.startForegroundService(app, Intent(app, RoomService::class.java))
        } catch (_: IllegalStateException) {
            // Android 12+ ไม่ให้เริ่มจากเบื้องหลังในบางจังหวะ — เปิดแอปครั้งหน้าค่อยเริ่ม
        }
    }
}

/** เปิดเครื่องเสร็จ / แอปเพิ่งอัปเดต → กลับเข้าห้องเบื้องหลังเอง */
class StartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as PubPabApplication
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED -> app.background.start()
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                // แอปติดตั้งเวอร์ชันนี้ให้ตัวเอง (ระบบปิดแอปตอนติดตั้ง) → บอกว่าเสร็จแล้ว แตะเพื่อเปิด
                if (app.prefs.updatingTo == BuildConfig.VERSION_CODE.toLong()) {
                    app.prefs.updatingTo = 0
                    app.notifier.updated(BuildConfig.VERSION_NAME)
                }
                app.background.start()
            }
        }
    }
}

/** ปุ่มในแจ้งเตือน: ตอบกลับ, ปัดทิ้ง, ปิดทำงานเบื้องหลัง */
class NotificationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as PubPabApplication
        when (intent.action) {
            ACTION_REPLY -> {
                val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(KEY_REPLY)?.toString()?.trim()
                if (text.isNullOrEmpty()) return
                app.notifier.replied(text, sent = app.controller.sendText(text))
            }
            ACTION_DISMISS -> app.notifier.dismissed()
            ACTION_STOP -> app.background.setEnabled(false)
        }
    }

    companion object {
        const val ACTION_REPLY = "online.olilo.pubpab.REPLY"
        const val ACTION_DISMISS = "online.olilo.pubpab.DISMISS"
        const val ACTION_STOP = "online.olilo.pubpab.STOP_BACKGROUND"
        const val KEY_REPLY = "reply"
    }
}
