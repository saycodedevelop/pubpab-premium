package online.olilo.pubpab

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * คนที่บล็อกไว้ — เก็บในเครื่องนี้อย่างเดียว ไม่บอก server และอีกฝ่ายไม่รู้
 * id = peer id ที่ server ให้ (แอปกับเว็บใช้ id เดิมทุกครั้งที่กลับเข้าห้อง), name = ชื่อตอนบล็อก (แสดงในหน้าตั้งค่า)
 */
data class BlockedPeer(val id: String, val name: String)

object BlockList {
    /** เก็บไม่เกินเท่านี้ — เกินแล้วทิ้งคนที่บล็อกไว้นานสุด */
    const val MAX = 100

    /** เพิ่มไว้ท้ายสุด (บล็อกซ้ำ = ย้ายไปท้ายและใช้ชื่อล่าสุด) */
    fun add(list: List<BlockedPeer>, peer: BlockedPeer): List<BlockedPeer> =
        (list.filter { it.id != peer.id } + peer).takeLast(MAX)

    fun remove(list: List<BlockedPeer>, id: String): List<BlockedPeer> = list.filter { it.id != id }

    fun encode(list: List<BlockedPeer>): String =
        JSONArray(list.map { JSONObject().put("id", it.id).put("name", it.name) }).toString()

    /** อ่านจากที่เก็บไว้ — ไฟล์เสีย/ว่าง = ยังไม่ได้บล็อกใคร */
    fun decode(json: String?): List<BlockedPeer> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            val a = JSONArray(json)
            val peers = (0 until a.length()).mapNotNull { i ->
                val o = a.optJSONObject(i) ?: return@mapNotNull null
                val id = o.optString("id")
                if (id.isEmpty()) null else BlockedPeer(id, o.optString("name"))
            }
            peers.fold(emptyList<BlockedPeer>(), ::add)
        } catch (_: JSONException) {
            emptyList()
        }
    }
}
