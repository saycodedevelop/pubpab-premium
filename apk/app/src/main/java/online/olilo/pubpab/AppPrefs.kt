package online.olilo.pubpab

import android.content.Context
import androidx.core.content.edit

/** ค่าตั้งค่าของแอปที่ไม่ใช่ตัวตน (ไฟล์เดียวกับ [Identity]) */
class AppPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("pubpab", Context.MODE_PRIVATE)

    /** อยู่ในห้องต่อตอนปิดแอป + เปิดเองหลังเปิดเครื่อง (ค่าเริ่มต้น: เปิด) */
    var background: Boolean
        get() = prefs.getBoolean(KEY_BACKGROUND, true)
        set(value) = prefs.edit { putBoolean(KEY_BACKGROUND, value) }

    /** เวลา (ของ server) ของข้อความล่าสุดที่เห็นในแอปหรือเด้งแจ้งเตือนไปแล้ว — 0 = ยังไม่เคยเข้าห้อง */
    var lastAlertTs: Long
        get() = prefs.getLong(KEY_LAST_ALERT, 0)
        set(value) = prefs.edit { putLong(KEY_LAST_ALERT, value) }

    /** ถามสิทธิ์แจ้งเตือน (Android 13+) ไปแล้ว — ครั้งต่อไปพาไปหน้าตั้งค่าแทน */
    var askedNotifications: Boolean
        get() = prefs.getBoolean(KEY_ASKED_NOTIFICATIONS, false)
        set(value) = prefs.edit { putBoolean(KEY_ASKED_NOTIFICATIONS, value) }

    /** versionCode ที่แอปกำลังติดตั้งให้ตัวเอง — เปิดเวอร์ชันใหม่แล้วเด้ง "อัปเดตแล้ว แตะเพื่อเปิด" (0 = ไม่มี) */
    var updatingTo: Long
        get() = prefs.getLong(KEY_UPDATING_TO, 0)
        set(value) = prefs.edit { putLong(KEY_UPDATING_TO, value) }

    /** คนที่บล็อกไว้ (ดู [BlockList]) เรียงจากเก่าไปใหม่ */
    var blocked: List<BlockedPeer>
        get() = BlockList.decode(prefs.getString(KEY_BLOCKED, null))
        set(value) = prefs.edit { putString(KEY_BLOCKED, BlockList.encode(value)) }

    /** เวอร์ชันข้อกำหนดการใช้งานที่กดยอมรับแล้ว (ดู [Terms]) — null = ยังไม่เคยยอมรับ */
    var termsAccepted: String?
        get() = prefs.getString(KEY_TERMS, null)
        set(value) = prefs.edit { putString(KEY_TERMS, value) }

    private companion object {
        const val KEY_TERMS = "terms_accepted"
        const val KEY_BACKGROUND = "background"
        const val KEY_LAST_ALERT = "last-alert-ts"
        const val KEY_ASKED_NOTIFICATIONS = "asked-notifications"
        const val KEY_UPDATING_TO = "updating-to"
        const val KEY_BLOCKED = "blocked"
    }
}
