package online.olilo.pubpab

import android.content.Context
import android.content.res.Configuration
import online.olilo.pubpab.protocol.DeviceInfo
import online.olilo.pubpab.protocol.Protocol
import java.security.SecureRandom
import kotlin.random.Random
import kotlin.random.asKotlinRandom

/** ชื่อ / peer id / ห้องล่าสุด — เก็บในเครื่อง เปิดแอปใหม่ยังเป็นคนเดิม */
class Identity(context: Context) {
    private val prefs = context.getSharedPreferences("pubpab", Context.MODE_PRIVATE)
    private val tablet = context.resources.configuration.smallestScreenWidthDp >= 600 ||
        context.resources.configuration.screenLayout and Configuration.SCREENLAYOUT_SIZE_MASK >= Configuration.SCREENLAYOUT_SIZE_LARGE

    var name: String
        get() = prefs.getString(KEY_NAME, null) ?: randomName().also { name = it }
        set(value) = prefs.edit().putString(KEY_NAME, value).apply()

    /** server ให้ id เดิมถ้ายังว่าง → ข้อความเก่าในห้องยังเป็นของเรา */
    var peerId: String?
        get() = prefs.getString(KEY_PEER_ID, null)
        set(value) = prefs.edit().putString(KEY_PEER_ID, value).apply()

    /** null = ห้องอัตโนมัติ (Wi-Fi เดียวกันเห็นกัน) */
    var roomCode: String?
        get() = prefs.getString(KEY_ROOM, null)?.takeIf { Protocol.ROOM_CODE.matches(it) }
        set(value) = prefs.edit().putString(KEY_ROOM, value).apply()

    val device: DeviceInfo get() = DeviceInfo(type = if (tablet) "tablet" else "mobile", os = "Android", browser = "แอป PubPab")

    companion object {
        private const val KEY_NAME = "name"
        private const val KEY_PEER_ID = "peer-id"
        private const val KEY_ROOM = "room"
        private val secure = SecureRandom().asKotlinRandom()

        // ชุดเดียวกับเว็บ (client/src/lib/identity.ts)
        val THINGS = listOf(
            "ส้มโอ", "มะม่วง", "แตงโม", "ทุเรียน", "มังคุด", "เงาะ", "ลำไย", "กล้วย",
            "แมว", "ช้าง", "นกฮูก", "เต่า", "กระต่าย", "แพนด้า", "ปลาทอง", "ไดโนเสาร์",
        )
        val COLORS = listOf("สีฟ้า", "สีชมพู", "สีทอง", "สีเขียว", "สีส้ม", "สีม่วง", "สีแดง", "สีเงิน", "สีขาว", "สีครีม")

        fun randomName(random: Random = Random.Default): String = THINGS.random(random) + COLORS.random(random)

        fun randomRoomCode(random: Random = secure): String = (100_000 + random.nextInt(900_000)).toString()
    }
}
