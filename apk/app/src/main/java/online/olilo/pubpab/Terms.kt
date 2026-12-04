package online.olilo.pubpab

import android.net.Uri

/**
 * ข้อกำหนดการใช้งาน (https://pubpab.olilo.online/terms) — ต้องกดยอมรับก่อนสร้างเนื้อหาครั้งแรก:
 * ส่งข้อความ แนบไฟล์ แชร์ไฟล์จากแอปอื่น หรือเปลี่ยนชื่อ (Google Play กำหนดสำหรับแอปที่มีเนื้อหาจากผู้ใช้)
 * อ่าน รับไฟล์ คัดลอก รายงาน และบล็อก ไม่ต้องยอมรับก่อน
 */
object Terms {
    /** เปลี่ยนเมื่อข้อกำหนดเปลี่ยนสาระสำคัญ → ทุกคนต้องกดยอมรับใหม่ (ค่าเดียวกับ TERMS_VERSION ของเว็บ) */
    const val VERSION = "2026-12-05"

    /** [stored] = เวอร์ชันที่เคยกดยอมรับ (null = ยังไม่เคย) */
    fun accepted(stored: String?): Boolean = stored == VERSION
}

/** สิ่งที่ผู้ใช้กำลังจะทำ — ค้างไว้ระหว่างถามข้อกำหนด กดยอมรับแล้วทำต่อ กด "ไว้ก่อน" แล้วทิ้ง */
sealed interface PendingAction {
    data class SendText(val text: String) : PendingAction
    data object PickFiles : PendingAction
    data class Share(val uris: List<Uri>) : PendingAction
    data class Rename(val name: String) : PendingAction
}
