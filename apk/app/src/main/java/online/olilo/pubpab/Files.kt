package online.olilo.pubpab

import android.content.ContentResolver
import android.content.ContentValues
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import online.olilo.pubpab.net.LanServer
import java.io.FileInputStream
import java.io.InputStream
import java.io.OutputStream

/** ไฟล์ที่ผู้ใช้เลือก (content://) — อ่านตอนมีคนโหลด ไม่ก๊อปเก็บในแอป */
class UriSource private constructor(
    private val resolver: ContentResolver,
    private val uri: Uri,
    override val name: String,
    override val size: Long,
    override val mime: String,
) : LanServer.Source {

    override fun open(offset: Long): InputStream {
        val afd = resolver.openAssetFileDescriptor(uri, "r") ?: error("can't open $uri")
        val input = afd.createInputStream()
        if (offset > 0) {
            // ไฟล์จริงบนดิสก์ข้ามได้ทันที, อย่างอื่น (เช่นไฟล์จาก cloud) ต้องอ่านทิ้ง
            if (input is FileInputStream) input.channel.position(input.channel.position() + offset)
            else input.skipFully(offset)
        }
        return input
    }

    companion object {
        /**
         * null = อ่านขนาดไฟล์ไม่ได้ (ส่งแบบนี้ไม่ได้ เพราะต้องบอกขนาดก่อน)
         * [untitled] = ชื่อไฟล์ที่ใช้ถ้าอ่านชื่อจริงไม่ได้ (คนอื่นในห้องเห็นชื่อนี้)
         */
        fun from(resolver: ContentResolver, uri: Uri, untitled: String): UriSource? {
            var name: String? = null
            var size = -1L
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    name = c.getString(0)
                    if (!c.isNull(1)) size = c.getLong(1)
                }
            }
            if (size < 0) size = runCatching { resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } }.getOrNull() ?: -1
            if (size < 0) return null
            val fileName = name?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment ?: untitled
            val mime = resolver.getType(uri) ?: mimeOf(fileName)
            return UriSource(resolver, uri, fileName, size, mime)
        }
    }
}

private fun InputStream.skipFully(n: Long) {
    var left = n
    while (left > 0) {
        val skipped = skip(left)
        if (skipped > 0) left -= skipped
        else if (read() < 0) error("file is shorter than expected") else left--
    }
}

fun mimeOf(name: String): String =
    MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase()) ?: "application/octet-stream"

/** ไฟล์ที่รับมาเก็บใน Download/PubPab (ไม่ต้องขอสิทธิ์ตั้งแต่ Android 10) */
class DownloadTarget private constructor(private val resolver: ContentResolver, val uri: Uri) {

    fun output(): OutputStream = resolver.openOutputStream(uri, "w") ?: error("can't open $uri for writing")

    /** เขียนครบแล้ว → ให้แอปอื่น (คลังรูป, ตัวจัดการไฟล์) เห็นไฟล์ */
    fun publish() {
        resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
    }

    fun discard() {
        runCatching { resolver.delete(uri, null, null) }
    }

    companion object {
        const val FOLDER = "PubPab"

        fun create(resolver: ContentResolver, name: String, mime: String): DownloadTarget {
            // ใช้ชนิดไฟล์ตามนามสกุล — ถ้าไม่ตรง MediaStore จะต่อนามสกุลให้เอง (รูป.jpg → รูป.jpg.png)
            val type = mimeOf(name).takeIf { it != "application/octet-stream" } ?: mime
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, type)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$FOLDER")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: error("can't create $name in Download")
            return DownloadTarget(resolver, uri)
        }
    }
}
