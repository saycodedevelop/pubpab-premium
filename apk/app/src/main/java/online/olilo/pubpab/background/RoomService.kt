package online.olilo.pubpab.background

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import online.olilo.pubpab.PubPabApplication

/**
 * ให้แอปอยู่ในห้องต่อหลังปิดหน้าแอป (และหลังเปิดเครื่อง) เพื่อเด้งแจ้งเตือนข้อความใหม่
 *
 * foreground service แบบ remoteMessaging — ระบบไม่ปิดแอปและไม่ตัดเน็ตตอนเครื่องพัก (Doze)
 * ตัวการเชื่อมต่อจริงอยู่ใน ChatController ตัวเดียวกับหน้าแอป
 */
class RoomService : Service() {
    private val scope = MainScope()
    private var wakeLock: PowerManager.WakeLock? = null
    private val app get() = application as PubPabApplication

    override fun onCreate() {
        super.onCreate()
        val controller = app.controller
        val notifier = app.notifier
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING else 0
        try {
            ServiceCompat.startForeground(this, Notifier.ID_SERVICE, notifier.service(notifier.serviceText(controller.state.value)), type)
        } catch (_: IllegalStateException) {
            // Android 12+: เริ่มจากเบื้องหลังไม่ได้ (เช่นระบบเปิด service ใหม่หลังถูกปิด) — รอเปิดแอปครั้งหน้า
            stopSelf()
            return
        }
        // ข้อความมาตอนจอดับ: ให้ CPU ตื่นพอจะเด้งแจ้งเตือน (ไม่กี่วินาทีต่อข้อความ)
        val lock = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PubPab:message")
            .apply { setReferenceCounted(false) }
        wakeLock = lock
        controller.keepAwake = { lock.acquire(WAKE_MS) }
        controller.start()
        scope.launch {
            controller.state.map(notifier::serviceText).distinctUntilChanged().drop(1).collect(notifier::updateService)
        }
    }

    /** เรียกทุกครั้งที่เปิดหน้าแอป — วาดแจ้งเตือนใหม่ (เผื่อเพิ่งอนุญาตให้แจ้งเตือน) */
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (wakeLock != null) app.notifier.updateService(app.notifier.serviceText(app.controller.state.value))
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        val controller = app.controller
        controller.keepAwake = null
        wakeLock?.takeIf { it.isHeld }?.release()
        // ปิดทำงานเบื้องหลังตอนหน้าแอปไม่ได้เปิดอยู่ = ออกจากห้อง
        if (!controller.uiVisible) controller.pause()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private companion object {
        const val WAKE_MS = 5_000L
    }
}
