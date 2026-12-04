package online.olilo.pubpab

import android.content.Context
import android.content.res.Configuration
import online.olilo.pubpab.protocol.DeviceInfo
import online.olilo.pubpab.protocol.Protocol
import java.security.SecureRandom
import java.util.Locale
import kotlin.random.Random
import kotlin.random.asKotlinRandom

/** ชื่อ / peer id / ห้องล่าสุด — เก็บในเครื่อง เปิดแอปใหม่ยังเป็นคนเดิม */
class Identity(private val context: Context) {
    private val prefs = context.getSharedPreferences("pubpab", Context.MODE_PRIVATE)
    private val tablet = context.resources.configuration.smallestScreenWidthDp >= 600 ||
        context.resources.configuration.screenLayout and Configuration.SCREENLAYOUT_SIZE_MASK >= Configuration.SCREENLAYOUT_SIZE_LARGE

    var name: String
        get() = prefs.getString(KEY_NAME, null) ?: randomName(locale).also { name = it }
        set(value) = prefs.edit().putString(KEY_NAME, value).apply()

    /** server ให้ id เดิมถ้ายังว่าง → ข้อความเก่าในห้องยังเป็นของเรา */
    var peerId: String?
        get() = prefs.getString(KEY_PEER_ID, null)
        set(value) = prefs.edit().putString(KEY_PEER_ID, value).apply()

    /** null = ห้องอัตโนมัติ (Wi-Fi เดียวกันเห็นกัน) */
    var roomCode: String?
        get() = prefs.getString(KEY_ROOM, null)?.takeIf { Protocol.ROOM_CODE.matches(it) }
        set(value) = prefs.edit().putString(KEY_ROOM, value).apply()

    /** ภาษาที่แอปแสดงอยู่ตอนนี้ (ตั้งแยกต่อแอปได้ตั้งแต่ Android 13 — ตอนทำงานเบื้องหลังก็ใช้ภาษานี้) */
    val locale: Locale get() = context.localized().resources.configuration.locales[0]

    /** browser = ป้ายที่คนอื่นเห็น ("แอป PubPab") ตามภาษาของเครื่องนี้ เหมือนเว็บ */
    val device: DeviceInfo
        get() = DeviceInfo(type = if (tablet) "tablet" else "mobile", os = "Android", browser = context.localized().getString(R.string.device_app))

    companion object {
        private const val KEY_NAME = "name"
        private const val KEY_PEER_ID = "peer-id"
        private const val KEY_ROOM = "room"
        private val secure = SecureRandom().asKotlinRandom()

        /** ชื่อสุ่มตามภาษาของแอป (ชุดคำเดียวกับเว็บ) — ชื่อที่ตั้งไว้แล้วไม่เปลี่ยนตาม */
        fun randomName(locale: Locale, random: Random = Random.Default): String = RandomNames.random(locale, random)

        fun randomRoomCode(random: Random = secure): String = (100_000 + random.nextInt(900_000)).toString()
    }
}
