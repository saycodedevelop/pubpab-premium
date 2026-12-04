package online.olilo.pubpab

import online.olilo.pubpab.protocol.Protocol
import online.olilo.pubpab.protocol.ServerMsg
import org.junit.Assert.assertEquals
import org.junit.Test

/** error จาก server แปลตาม code + limit (ข้อความไทยใน message ไม่ใช้) — แบบเดียวกับ serverError ของเว็บ */
class UiTextTest {
    @Test
    fun serverErrorsByCode() {
        assertEquals(uiText(R.string.error_bad_request), serverErrorText("bad-request", null))
        assertEquals(uiText(R.string.error_rate_limited), serverErrorText("rate-limited", null))
        assertEquals(uiText(R.string.error_not_ready), serverErrorText("not-ready", null))
        // code ที่ไม่ต้องใช้ตัวเลข: มี limit มาก็ไม่สน
        assertEquals(uiText(R.string.error_rate_limited), serverErrorText("rate-limited", 5))
    }

    @Test
    fun serverErrorsWithLimit() {
        assertEquals(UiText.Plural(R.plurals.error_room_full_limit, 8), serverErrorText("room-full", 8))
        assertEquals(UiText.Plural(R.plurals.error_too_long_limit, 4000), serverErrorText("too-long", 4000))
        assertEquals(UiText.Plural(R.plurals.error_join_limited_limit, 1), serverErrorText("join-limited", 1))
    }

    @Test
    fun serverErrorsWithoutLimit() {
        assertEquals(uiText(R.string.error_room_full), serverErrorText("room-full", null))
        assertEquals(uiText(R.string.error_too_long), serverErrorText("too-long", null))
        assertEquals(uiText(R.string.error_join_limited), serverErrorText("join-limited", null))
    }

    @Test
    fun unknownCodeFallsBack() {
        assertEquals(uiText(R.string.error_unknown), serverErrorText("brand-new-code", null))
        assertEquals(uiText(R.string.error_unknown), serverErrorText("", 3))
    }

    /** ทางเดินจริง: JSON จาก server → ServerMsg.Error → ข้อความ */
    @Test
    fun fromServerJson() {
        val msg = Protocol.parse("""{"t":"error","code":"join-limited","message":"เข้าห้องรหัสใหม่บ่อยเกินไป","limit":10}""") as ServerMsg.Error
        assertEquals(UiText.Plural(R.plurals.error_join_limited_limit, 10), serverErrorText(msg.code, msg.limit))
        val old = Protocol.parse("""{"t":"error","code":"room-full","message":"ห้องเต็มแล้ว"}""") as ServerMsg.Error
        assertEquals(uiText(R.string.error_room_full), serverErrorText(old.code, old.limit))
    }

    @Test
    fun argsAreKeptForFormatting() {
        assertEquals(UiText.Res(R.string.notice_send_failed, listOf("รูป.jpg")), uiText(R.string.notice_send_failed, "รูป.jpg"))
    }
}
