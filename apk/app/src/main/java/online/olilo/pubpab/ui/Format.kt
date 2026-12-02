package online.olilo.pubpab.ui

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 1536 → "1.5 KB" (แบบเดียวกับเว็บ) */
fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val units = listOf("KB", "MB", "GB", "TB")
    var value = bytes / 1024.0
    var i = 0
    while (value >= 1024 && i < units.lastIndex) {
        value /= 1024
        i++
    }
    val text = if (value >= 100) "%.0f".format(Locale.US, value) else "%.1f".format(Locale.US, value)
    return "$text ${units[i]}"
}

/** " · 12.3 MB/s" (ไม่แสดงถ้ายังวัดไม่ได้) */
fun rate(bytesPerSec: Long): String = if (bytesPerSec > 0) " · ${formatBytes(bytesPerSec)}/s" else ""

fun formatTime(ts: Long): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ts))

/** "123456" → "123 456" */
fun formatRoomCode(code: String): String = if (code.length == 6) "${code.take(3)} ${code.drop(3)}" else code
