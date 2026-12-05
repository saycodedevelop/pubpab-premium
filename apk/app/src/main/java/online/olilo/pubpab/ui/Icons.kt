package online.olilo.pubpab.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * ไอคอนเส้นที่ material-icons-core ไม่มี (วาดเอง 24x24 เส้นหนา 2)
 * mirror = กลับซ้าย-ขวาเองในภาษาที่เขียนขวาไปซ้าย (อาหรับ) เหมือน Icons.AutoMirrored ของ Material
 */
object PubPabIcons {
    val Download = line("download", "M12 3v12", "M7 10l5 5 5-5", "M5 21h14")
    val File = line("file", "M14 3H7a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8z", "M14 3v5h5", mirror = true)
    val Monitor = line("monitor", "M4 4h16a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1z", "M8 21h8", "M12 16v5")
    val Phone = line("phone", "M8 2h8a2 2 0 0 1 2 2v16a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2z", "M11 18h2")
    val Attach = line("attach", "M12 5v14", "M5 12h14")
    /** เอกสารมีบรรทัด — ลิงก์ข้อกำหนดการใช้งาน */
    val Terms = line("terms", "M14 3H7a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8z", "M14 3v5h5", "M9 13h6", "M9 17h6", mirror = true)
    val Open = line("open", "M14 4h6v6", "M20 4l-9 9", "M18 14v5a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1h5", mirror = true)

    /** สายฟ้าของโลโก้ (เหมือน favicon เว็บ, กรอบ 64) */
    val Bolt: ImageVector = ImageVector.Builder("bolt", 24.dp, 24.dp, 64f, 64f)
        .addPath(addPathNodes("M36 8 16 36h14l-4 20 22-30H34l2-18z"), fill = SolidColor(Color.Black))
        .build()

    private fun line(name: String, vararg paths: String, mirror: Boolean = false): ImageVector {
        val b = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f, autoMirror = mirror)
        for (d in paths) {
            b.addPath(
                pathData = addPathNodes(d),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
        return b.build()
    }
}
