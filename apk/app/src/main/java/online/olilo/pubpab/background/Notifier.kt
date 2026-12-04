package online.olilo.pubpab.background

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import online.olilo.pubpab.ChatAlerts
import online.olilo.pubpab.ChatState
import online.olilo.pubpab.Connection
import online.olilo.pubpab.MainActivity
import online.olilo.pubpab.R
import online.olilo.pubpab.localized
import online.olilo.pubpab.protocol.ChatMessage
import online.olilo.pubpab.protocol.FileMessage
import online.olilo.pubpab.protocol.TextMessage
import online.olilo.pubpab.ui.formatRoomCode

/**
 * แจ้งเตือนทั้งหมดของแอป
 * - ข้อความใหม่: รวมเป็นแชทเดียวต่อห้อง (MessagingStyle) ตอบกลับจากแจ้งเตือนได้
 * - ทำงานเบื้องหลัง: แจ้งเตือนค้างของ [RoomService] บอกสถานะห้อง + ปุ่มปิด
 * - อัปเดตแล้ว: หลังแอปติดตั้งเวอร์ชันใหม่ให้ตัวเอง (แอปถูกปิดตอนติดตั้ง แตะเพื่อเปิดใหม่)
 */
class Notifier(private val context: Context) : ChatAlerts {
    private val manager = NotificationManagerCompat.from(context)

    /** ข้อความตามภาษาที่เลือกให้แอป (ไม่ใช่ภาษาของเครื่อง) — ดู [localized] */
    private val strings: Context get() = context.localized()

    /** บรรทัดในแชทที่ยังไม่ได้อ่าน — from = null คือเราตอบจากแจ้งเตือน */
    private class Line(val text: CharSequence, val ts: Long, val from: Person?)

    private val unread = ArrayDeque<Line>()
    private var me: Person? = null
    private var title: String? = null

    /** สร้างช่องแจ้งเตือนทุกครั้งที่เปิดแอป (ชื่อช่องตามภาษาปัจจุบัน) */
    fun createChannels() {
        manager.createNotificationChannelsCompat(
            listOf(
                NotificationChannelCompat.Builder(CHANNEL_MESSAGES, NotificationManagerCompat.IMPORTANCE_HIGH)
                    .setName(strings.getString(R.string.channel_messages))
                    .setDescription(strings.getString(R.string.channel_messages_desc))
                    .build(),
                NotificationChannelCompat.Builder(CHANNEL_BACKGROUND, NotificationManagerCompat.IMPORTANCE_LOW)
                    .setName(strings.getString(R.string.channel_background))
                    .setDescription(strings.getString(R.string.channel_background_desc))
                    .setShowBadge(false)
                    .build(),
                NotificationChannelCompat.Builder(CHANNEL_APP, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName(strings.getString(R.string.channel_app))
                    .build(),
            ),
        )
    }

    /** ผู้ใช้อนุญาตให้แอปเด้งแจ้งเตือน (Android 13+ ต้องขอสิทธิ์ก่อน) */
    val enabled: Boolean
        get() = (Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            manager.areNotificationsEnabled()

    // --- ข้อความใหม่ ---

    override fun onNewMessages(messages: List<ChatMessage>, state: ChatState) {
        me = state.you?.let { Person.Builder().setName(it.name).setKey(it.id).build() }
        title = roomTitle(state)
        for (m in messages) unread.addLast(Line(describe(m), m.ts, Person.Builder().setName(m.from.name).setKey(m.from.id).build()))
        while (unread.size > MAX_LINES) unread.removeFirst()
        postMessages(alert = true)
    }

    override fun onSeen() {
        unread.clear()
        manager.cancel(ID_MESSAGES)
    }

    /** ปัดแจ้งเตือนทิ้ง — ครั้งหน้าเริ่มแชทในแจ้งเตือนใหม่ */
    fun dismissed() = unread.clear()

    /** ตอบจากแจ้งเตือนแล้ว — ใส่คำตอบลงในแชท (ส่งไม่ได้ = บอกในแชทเลย) */
    fun replied(text: String, sent: Boolean) {
        unread.addLast(Line(text, System.currentTimeMillis(), null))
        if (!sent) {
            val app = Person.Builder().setName(strings.getString(R.string.app_name)).setKey(APP_KEY).build()
            unread.addLast(Line(strings.getString(R.string.notice_not_connected), System.currentTimeMillis(), app))
        }
        postMessages(alert = false)
    }

    private fun describe(m: ChatMessage): CharSequence = when (m) {
        is TextMessage -> m.text
        is FileMessage -> strings.getString(R.string.notify_file, m.file.name)
    }

    @SuppressLint("MissingPermission") // ตรวจใน enabled แล้ว
    private fun postMessages(alert: Boolean) {
        if (unread.isEmpty() || !enabled) return
        val user = me ?: Person.Builder().setName(strings.getString(R.string.app_name)).setKey(APP_KEY).build()
        val style = NotificationCompat.MessagingStyle(user).setConversationTitle(title).setGroupConversation(true)
        for (line in unread) style.addMessage(line.text, line.ts, line.from)

        val reply = RemoteInput.Builder(NotificationReceiver.KEY_REPLY).setLabel(strings.getString(R.string.message_placeholder)).build()
        val replyAction = NotificationCompat.Action.Builder(
            R.drawable.ic_reply,
            strings.getString(R.string.notify_reply),
            // MUTABLE: ระบบต้องเติมข้อความที่พิมพ์ลงใน intent
            broadcast(NotificationReceiver.ACTION_REPLY, PendingIntent.FLAG_MUTABLE),
        )
            .addRemoteInput(reply)
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
            .setShowsUserInterface(false)
            .build()

        val notification = NotificationCompat.Builder(context, CHANNEL_MESSAGES)
            .setSmallIcon(R.drawable.ic_notification)
            .setStyle(style)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setContentIntent(openApp())
            .setDeleteIntent(broadcast(NotificationReceiver.ACTION_DISMISS, PendingIntent.FLAG_IMMUTABLE))
            .setAutoCancel(true)
            .setSilent(!alert)
            .setWhen(unread.last().ts)
            .setShowWhen(true)
            .addAction(replyAction)
            .build()
        manager.notify(ID_MESSAGES, notification)
    }

    // --- ทำงานเบื้องหลัง ---

    /** ข้อความใต้หัวข้อของแจ้งเตือนค้าง (เปลี่ยนเมื่อไหร่ค่อยอัปเดต) */
    fun serviceText(state: ChatState): String = when (state.connection) {
        Connection.Online -> {
            val count = state.peers.count { it.id != state.you?.id } + 1
            roomTitle(state) + " · " + strings.resources.getQuantityString(R.plurals.peers_online, count, count)
        }
        Connection.Connecting -> strings.getString(R.string.status_connecting)
        Connection.Offline -> strings.getString(R.string.status_offline)
    }

    fun service(text: String): Notification = NotificationCompat.Builder(context, CHANNEL_BACKGROUND)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentTitle(strings.getString(R.string.service_title))
        .setContentText(text)
        .setCategory(NotificationCompat.CATEGORY_SERVICE)
        .setOngoing(true)
        .setSilent(true)
        .setShowWhen(false)
        .setContentIntent(openApp())
        .addAction(0, strings.getString(R.string.service_stop), broadcast(NotificationReceiver.ACTION_STOP, PendingIntent.FLAG_IMMUTABLE))
        .build()

    @SuppressLint("MissingPermission")
    fun updateService(text: String) {
        if (enabled) manager.notify(ID_SERVICE, service(text))
    }

    // --- อัปเดตแอป ---

    @SuppressLint("MissingPermission")
    fun updated(version: String) {
        if (!enabled) return
        val notification = NotificationCompat.Builder(context, CHANNEL_APP)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(strings.getString(R.string.notify_updated_title, version))
            .setContentText(strings.getString(R.string.notify_updated_text))
            .setContentIntent(openApp())
            .setAutoCancel(true)
            .build()
        manager.notify(ID_UPDATED, notification)
    }

    private fun roomTitle(state: ChatState): String =
        state.roomCode?.let { strings.getString(R.string.status_room, formatRoomCode(it)) } ?: strings.getString(R.string.status_auto_room)

    private fun openApp(): PendingIntent {
        // เหมือนแตะไอคอนแอป: กลับไปหน้าเดิมถ้าเปิดค้างอยู่
        val intent = Intent(context, MainActivity::class.java).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun broadcast(action: String, mutability: Int): PendingIntent {
        val intent = Intent(context, NotificationReceiver::class.java).setAction(action)
        return PendingIntent.getBroadcast(context, action.hashCode(), intent, mutability or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    companion object {
        const val CHANNEL_MESSAGES = "messages"
        const val CHANNEL_BACKGROUND = "background"
        const val CHANNEL_APP = "app"
        const val ID_SERVICE = 1
        const val ID_MESSAGES = 2
        const val ID_UPDATED = 3
        private const val MAX_LINES = 12
        private const val APP_KEY = "pubpab"
    }
}
