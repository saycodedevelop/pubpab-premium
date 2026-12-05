package online.olilo.pubpab.background

import online.olilo.pubpab.protocol.ChatMessage

/**
 * เลือกข้อความที่ต้องเด้งแจ้งเตือน: ของคนอื่นที่ไม่ได้บล็อก, ตอนไม่ได้เปิดหน้าแอป, และยังไม่เคยเห็น/แจ้งไปแล้ว
 *
 * จำเวลา (ของ server) ของข้อความล่าสุดที่จัดการไปแล้วไว้ในเครื่อง [save] เพื่อให้
 * ต่อห้องใหม่ (เน็ตหลุด, เปิดเครื่อง, สลับ Wi-Fi) แล้วไม่เด้งประวัติเก่าในห้องซ้ำ
 */
class AlertFilter(private var lastTs: Long, private val save: (Long) -> Unit) {

    /** ข้อความใหม่ระหว่างอยู่ในห้อง (ใหม่เสมอ ไม่ต้องเทียบเวลา) — true = เด้งแจ้งเตือน, [blocked] = peer id ที่บล็อกไว้ */
    fun onMessage(message: ChatMessage, me: String?, visible: Boolean, blocked: Set<String> = emptySet()): Boolean {
        val alert = !visible && message.from.id != me && message.from.id !in blocked
        handled(message.ts)
        return alert
    }

    /**
     * เข้าห้องแล้วได้ประวัติข้อความ — คืนข้อความที่มาระหว่างหลุดไป (ไม่เกิน [MAX_FROM_HISTORY] อัน)
     * เข้าห้องครั้งแรก หรือข้อความเก่ากว่า [RECENT_MS] (เช่นเพิ่งย้ายมา Wi-Fi นี้) ไม่ต้องเด้ง
     */
    fun onHistory(history: List<ChatMessage>, me: String?, visible: Boolean, now: Long, blocked: Set<String> = emptySet()): List<ChatMessage> {
        val first = lastTs == 0L
        val fresh = if (first || visible) emptyList()
        else history.filter { it.ts > lastTs && it.from.id != me && it.from.id !in blocked && it.ts >= now - RECENT_MS }.takeLast(MAX_FROM_HISTORY)
        val newest = history.maxOfOrNull { it.ts }
        when {
            newest != null -> handled(newest)
            // ห้องว่าง: เริ่มนับจากตอนนี้ — ข้อความแรกในห้องหลังจากนี้ถึงจะเด้ง
            first -> handled(now)
        }
        return fresh
    }

    /** เปิดหน้าแอปอยู่ = เห็นทุกข้อความแล้ว */
    fun seen(messages: List<ChatMessage>) {
        messages.maxOfOrNull { it.ts }?.let(::handled)
    }

    private fun handled(ts: Long) {
        if (ts <= lastTs) return
        lastTs = ts
        save(ts)
    }

    companion object {
        const val RECENT_MS = 15 * 60 * 1000L
        const val MAX_FROM_HISTORY = 10
    }
}
