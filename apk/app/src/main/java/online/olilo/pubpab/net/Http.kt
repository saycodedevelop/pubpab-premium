package online.olilo.pubpab.net

import java.io.IOException
import java.io.InputStream

/** HTTP request แบบย่อที่ LanServer ต้องใช้ (มีแค่ GET/HEAD/OPTIONS ไม่มี body) */
data class HttpRequest(val method: String, val path: String, val query: Map<String, String>, val headers: Map<String, String>) {
    fun header(name: String): String? = headers[name.lowercase()]

    companion object {
        private const val MAX_HEAD = 8 * 1024

        /** null = ปิดการเชื่อมต่อก่อนส่งครบ / ไม่ใช่ HTTP — throw IOException ถ้า header ยาวเกิน */
        fun read(input: InputStream): HttpRequest? {
            val buf = ByteArray(MAX_HEAD)
            var n = 0
            while (true) {
                val b = input.read()
                if (b < 0) return null
                if (n == MAX_HEAD) throw IOException("header too large")
                buf[n++] = b.toByte()
                if (n >= 4 && buf[n - 4] == CR && buf[n - 3] == LF && buf[n - 2] == CR && buf[n - 1] == LF) break
            }
            return parse(String(buf, 0, n, Charsets.ISO_8859_1))
        }

        fun parse(head: String): HttpRequest? {
            val lines = head.split("\r\n")
            val parts = lines.first().split(' ')
            if (parts.size != 3 || !parts[2].startsWith("HTTP/1.")) return null
            val target = parts[1]
            val q = target.indexOf('?')
            val path = if (q < 0) target else target.substring(0, q)
            val query = if (q < 0) emptyMap() else target.substring(q + 1).split('&').mapNotNull { kv ->
                val eq = kv.indexOf('=')
                if (eq <= 0) null else kv.substring(0, eq) to kv.substring(eq + 1)
            }.toMap()
            val headers = lines.drop(1).mapNotNull { line ->
                val c = line.indexOf(':')
                if (c <= 0) null else line.substring(0, c).trim().lowercase() to line.substring(c + 1).trim()
            }.toMap()
            return HttpRequest(parts[0], path, query, headers)
        }

        private const val CR = '\r'.code.toByte()
        private const val LF = '\n'.code.toByte()
    }
}

sealed interface ByteRange {
    /** ทั้งไฟล์ (ไม่มี header Range) */
    data object Full : ByteRange

    /** last รวมตัวมันเอง (ตาม HTTP) */
    data class Part(val first: Long, val last: Long) : ByteRange {
        val length: Long get() = last - first + 1
    }

    data object Unsatisfiable : ByteRange

    companion object {
        /** รองรับช่วงเดียว: "bytes=100-", "bytes=100-199", "bytes=-500" — หลายช่วงถือว่าขอทั้งไฟล์ */
        fun parse(header: String?, size: Long): ByteRange {
            if (header == null) return Full
            val spec = header.trim()
            if (!spec.startsWith("bytes=") || spec.contains(',')) return Full
            val (a, b) = spec.removePrefix("bytes=").split('-', limit = 2).let { it.getOrNull(0).orEmpty() to it.getOrNull(1).orEmpty() }
            val first: Long
            val last: Long
            if (a.isEmpty()) {
                val suffix = b.toLongOrNull() ?: return Full
                if (suffix <= 0 || size == 0L) return Unsatisfiable
                first = maxOf(0, size - suffix)
                last = size - 1
            } else {
                first = a.toLongOrNull() ?: return Full
                last = if (b.isEmpty()) size - 1 else (b.toLongOrNull() ?: return Full).coerceAtMost(size - 1)
            }
            if (first >= size || last < first) return Unsatisfiable
            return Part(first, last)
        }
    }
}
