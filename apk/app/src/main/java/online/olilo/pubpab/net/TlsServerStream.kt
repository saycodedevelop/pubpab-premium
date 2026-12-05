package online.olilo.pubpab.net

import java.io.Closeable
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLEngineResult
import javax.net.ssl.SSLEngineResult.HandshakeStatus
import javax.net.ssl.SSLEngineResult.Status
import javax.net.ssl.SSLException

/**
 * TLS ฝั่ง server บน InputStream/OutputStream ธรรมดา (ใช้ [SSLEngine])
 *
 * [LanServer] อ่านไบต์แรกไปแล้วเพื่อดูว่าเป็น TLS ไหม จึงต้องป้อนไบต์นั้นคืนผ่าน [rawIn]
 * Android ไม่มี SSLSocketFactory.createSocket(socket, consumed, autoClose) แบบ JDK
 * และ SSLSocket ของ Android อ่านจาก socket ตรง ๆ — ทางนี้ทำงานเหมือนกันทั้งบนเครื่องและในเทส (JVM)
 */
internal class TlsServerStream(
    private val engine: SSLEngine,
    private val rawIn: InputStream,
    private val rawOut: OutputStream,
) : Closeable {
    private val packetSize = engine.session.packetBufferSize

    /** ข้อมูลเข้ารหัสที่อ่านมาแต่ยังไม่ได้ถอด (อยู่ในโหมดอ่าน) */
    private var netIn: ByteBuffer = ByteBuffer.allocate(packetSize).apply { flip() }

    /** ข้อมูลที่ถอดแล้วรอให้ผู้เรียกอ่าน (อยู่ในโหมดอ่าน) */
    private var appIn: ByteBuffer = ByteBuffer.allocate(engine.session.applicationBufferSize).apply { flip() }

    /** ข้อมูลเข้ารหัสรอส่ง (อยู่ในโหมดเขียน) — รวมหลาย record ต่อการส่งหนึ่งครั้ง */
    private var netOut: ByteBuffer = ByteBuffer.allocate(packetSize * 4)
    private var inboundDone = false

    val input: InputStream = object : InputStream() {
        override fun read(): Int {
            val one = ByteArray(1)
            return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xFF
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int = readApp(b, off, len)

        override fun available(): Int = appIn.remaining()
    }

    val output: OutputStream = object : OutputStream() {
        override fun write(b: Int) = writeApp(byteArrayOf(b.toByte()), 0, 1)

        override fun write(b: ByteArray, off: Int, len: Int) = writeApp(b, off, len)

        override fun flush() {
            flushNet()
            rawOut.flush()
        }
    }

    /** ทำ handshake ให้จบก่อนอ่าน/เขียน — ใบรับรองไม่ผ่านฝั่งโน้น / ไม่ใช่ TLS จริง → SSLException */
    fun handshake() {
        engine.useClientMode = false
        engine.beginHandshake()
        runHandshake()
    }

    /** ส่ง close_notify (ไม่ปิด socket — คนเรียกปิดเอง) */
    override fun close() {
        try {
            engine.closeOutbound()
            var rounds = 0
            while (!engine.isOutboundDone && rounds++ < 4) {
                wrap(EMPTY)
                flushNet()
            }
            rawOut.flush()
        } catch (_: IOException) {
            // อีกฝั่งปิดไปก่อนแล้ว
        }
    }

    private fun runHandshake() {
        while (true) {
            when (engine.handshakeStatus) {
                HandshakeStatus.NEED_TASK -> {
                    var task = engine.delegatedTask
                    while (task != null) {
                        task.run()
                        task = engine.delegatedTask
                    }
                }
                HandshakeStatus.NEED_WRAP -> {
                    if (wrap(EMPTY).status == Status.CLOSED) throw SSLException("TLS closed during handshake")
                    flushNet()
                }
                HandshakeStatus.NOT_HANDSHAKING, HandshakeStatus.FINISHED -> return
                else -> { // NEED_UNWRAP (และ NEED_UNWRAP_AGAIN ของ DTLS)
                    val r = unwrap()
                    if (r.status == Status.CLOSED) throw SSLException("TLS closed during handshake")
                    if (r.status == Status.BUFFER_UNDERFLOW || noProgress(r)) {
                        if (!fill()) throw EOFException("connection closed during TLS handshake")
                    }
                }
            }
        }
    }

    private fun readApp(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        while (!appIn.hasRemaining()) {
            if (inboundDone) return -1
            val r = unwrap()
            when {
                r.status == Status.CLOSED -> inboundDone = true
                r.status == Status.BUFFER_UNDERFLOW || noProgress(r) -> if (!fill()) inboundDone = true
            }
            if (!inboundDone && isHandshaking(engine.handshakeStatus)) runHandshake() // ข้อความหลัง handshake (เช่น KeyUpdate)
        }
        val n = minOf(len, appIn.remaining())
        appIn.get(b, off, n)
        return n
    }

    private fun writeApp(b: ByteArray, off: Int, len: Int) {
        val src = ByteBuffer.wrap(b, off, len)
        while (src.hasRemaining()) {
            val r = wrap(src)
            if (r.status == Status.CLOSED) throw SSLException("TLS connection closed")
            if (isHandshaking(engine.handshakeStatus)) {
                flushNet()
                runHandshake()
            }
            if (netOut.remaining() < packetSize) flushNet()
        }
        flushNet()
    }

    /** ถอดรหัสหนึ่ง record ลง [appIn] (ขยายถ้าไม่พอ) */
    private fun unwrap(): SSLEngineResult {
        while (true) {
            appIn.compact()
            val r = try {
                engine.unwrap(netIn, appIn)
            } finally {
                appIn.flip()
            }
            if (r.status != Status.BUFFER_OVERFLOW) return r
            appIn = ByteBuffer.allocate(appIn.remaining() + engine.session.applicationBufferSize).put(appIn).apply { flip() }
        }
    }

    /** เข้ารหัสลง [netOut] — เต็มก็ส่งออกก่อน (ยังเล็กไปก็ขยาย) */
    private fun wrap(src: ByteBuffer): SSLEngineResult {
        while (true) {
            val r = engine.wrap(src, netOut)
            if (r.status != Status.BUFFER_OVERFLOW) return r
            if (netOut.position() > 0) flushNet() else netOut = ByteBuffer.allocate(netOut.capacity() * 2)
        }
    }

    /** อ่านข้อมูลเข้ารหัสเพิ่มจากสาย — false = อีกฝั่งปิดแล้ว */
    private fun fill(): Boolean {
        netIn.compact()
        if (!netIn.hasRemaining()) {
            netIn.flip()
            netIn = ByteBuffer.allocate(netIn.capacity() + packetSize).put(netIn)
        }
        val n = try {
            rawIn.read(netIn.array(), netIn.arrayOffset() + netIn.position(), netIn.remaining())
        } finally {
            netIn.flip()
        }
        if (n > 0) netIn.limit(netIn.limit() + n)
        return n >= 0
    }

    private fun flushNet() {
        if (netOut.position() == 0) return
        netOut.flip()
        rawOut.write(netOut.array(), netOut.arrayOffset() + netOut.position(), netOut.remaining())
        netOut.clear()
    }

    private fun noProgress(r: SSLEngineResult) = r.status == Status.OK && r.bytesConsumed() == 0 && r.bytesProduced() == 0

    private fun isHandshaking(s: HandshakeStatus) = s != HandshakeStatus.NOT_HANDSHAKING && s != HandshakeStatus.FINISHED

    private companion object {
        val EMPTY: ByteBuffer = ByteBuffer.allocate(0)
    }
}
