package online.olilo.pubpab

import android.content.res.Resources
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes

/**
 * ข้อความที่จะแสดง — เก็บเป็น id ของ resource แล้วค่อยแปลงตอนแสดง
 * (เปลี่ยนภาษาแล้วข้อความที่ค้างอยู่ก็เปลี่ยนตาม, เทสบน JVM ได้โดยไม่ต้องมี Resources)
 */
sealed interface UiText {
    fun resolve(res: Resources): String

    data class Res(@StringRes val id: Int, val args: List<Any> = emptyList()) : UiText {
        override fun resolve(res: Resources): String = res.getString(id, *args.toTypedArray())
    }

    /** ตัวเลข [count] ใช้ทั้งเลือกรูปพหูพจน์และเป็น %1$d */
    data class Plural(@PluralsRes val id: Int, val count: Int) : UiText {
        override fun resolve(res: Resources): String = res.getQuantityString(id, count, count)
    }
}

fun uiText(@StringRes id: Int, vararg args: Any): UiText = UiText.Res(id, args.toList())

/**
 * error จาก server ตาม code (message ที่ server ส่งมาเป็นภาษาไทยเสมอ เลยไม่ใช้) — เหมือน serverError ของเว็บ
 * [limit] = ตัวเลขประกอบ: room-full = คนสูงสุด, too-long = ตัวอักษรสูงสุด, join-limited = นาทีที่ต้องรอ
 */
fun serverErrorText(code: String, limit: Int?): UiText = when (code) {
    "bad-request" -> uiText(R.string.error_bad_request)
    "rate-limited" -> uiText(R.string.error_rate_limited)
    "room-full" -> limit?.let { UiText.Plural(R.plurals.error_room_full_limit, it) } ?: uiText(R.string.error_room_full)
    "too-long" -> limit?.let { UiText.Plural(R.plurals.error_too_long_limit, it) } ?: uiText(R.string.error_too_long)
    "not-ready" -> uiText(R.string.error_not_ready)
    "join-limited" -> limit?.let { UiText.Plural(R.plurals.error_join_limited_limit, it) } ?: uiText(R.string.error_join_limited)
    else -> uiText(R.string.error_unknown)
}
