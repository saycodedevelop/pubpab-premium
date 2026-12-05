package online.olilo.pubpab.background

import online.olilo.pubpab.protocol.ChatMessage
import online.olilo.pubpab.protocol.DeviceInfo
import online.olilo.pubpab.protocol.Peer
import online.olilo.pubpab.protocol.TextMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertFilterTest {
    private val device = DeviceInfo("mobile", "Android", "PubPab app")
    private val me = Peer("me", "Me", device)
    private val friend = Peer("friend", "Friend", device)
    private val now = 10_000_000L

    private fun msg(id: String, ts: Long, from: Peer = friend): ChatMessage = TextMessage(id, ts, from, "text $id")

    private class Saved {
        var value = 0L
        val save: (Long) -> Unit = { value = it }
    }

    @Test
    fun alertsOthersOnlyWhileAppIsHidden() {
        val saved = Saved()
        val f = AlertFilter(1, saved.save)
        assertTrue(f.onMessage(msg("a", 100), me.id, visible = false))
        assertFalse("ข้อความของเราเอง", f.onMessage(msg("b", 200, from = me), me.id, visible = false))
        assertFalse("เปิดหน้าแอปอยู่", f.onMessage(msg("c", 300), me.id, visible = true))
        assertEquals(300, saved.value)
    }

    @Test
    fun firstJoinNeverAlertsOldHistory() {
        val saved = Saved()
        val f = AlertFilter(0, saved.save)
        assertEquals(emptyList<ChatMessage>(), f.onHistory(listOf(msg("a", now - 1000), msg("b", now - 500)), me.id, visible = false, now = now))
        assertEquals(now - 500, saved.value)
        // ต่อใหม่ได้ประวัติเดิม + ข้อความที่มาระหว่างหลุด
        val history = listOf(msg("a", now - 1000), msg("b", now - 500), msg("c", now + 100), msg("d", now + 200, from = me))
        assertEquals(listOf("c"), f.onHistory(history, me.id, visible = false, now = now + 300).map { it.id })
        // ต่อใหม่อีกรอบ ไม่เด้งซ้ำ
        assertEquals(emptyList<ChatMessage>(), f.onHistory(history, me.id, visible = false, now = now + 400))
    }

    @Test
    fun emptyRoomStartsCountingNow() {
        val saved = Saved()
        val f = AlertFilter(0, saved.save)
        assertEquals(emptyList<ChatMessage>(), f.onHistory(emptyList(), me.id, visible = false, now = now))
        assertEquals(now, saved.value)
        assertEquals(listOf("x"), f.onHistory(listOf(msg("x", now + 50)), me.id, visible = false, now = now + 60).map { it.id })
    }

    @Test
    fun skipsOldMessagesFromANewRoomAndCapsTheBatch() {
        val f = AlertFilter(1, Saved().save)
        val old = msg("old", now - AlertFilter.RECENT_MS - 1)
        val recent = (1..15).map { msg("r$it", now - 1000 + it) }
        val fresh = f.onHistory(listOf(old) + recent, me.id, visible = false, now = now)
        assertEquals((6..15).map { "r$it" }, fresh.map { it.id })
    }

    @Test
    fun blockedPeopleNeverAlert() {
        val saved = Saved()
        val f = AlertFilter(1, saved.save)
        val troll = Peer("troll", "Troll", device)
        val blocked = setOf(troll.id)
        assertFalse(f.onMessage(msg("a", 100, from = troll), me.id, visible = false, blocked = blocked))
        assertTrue(f.onMessage(msg("b", 200), me.id, visible = false, blocked = blocked))
        assertEquals("ข้อความของคนที่บล็อกก็นับว่าจัดการแล้ว", 200, saved.value)
        // ต่อห้องใหม่: ข้อความที่พลาดไปของคนที่บล็อกก็ไม่เด้ง
        val history = listOf(msg("c", now - 300, from = troll), msg("d", now - 200), msg("e", now - 100, from = troll))
        assertEquals(listOf("d"), f.onHistory(history, me.id, visible = false, now = now, blocked = blocked).map { it.id })
        assertEquals(now - 100, saved.value)
    }

    @Test
    fun seenMessagesAreNotAlertedAfterReconnect() {
        val saved = Saved()
        val f = AlertFilter(1, saved.save)
        val history = listOf(msg("a", now - 100), msg("b", now - 50))
        assertEquals(emptyList<ChatMessage>(), f.onHistory(history, me.id, visible = true, now = now))
        f.seen(history)
        assertEquals(emptyList<ChatMessage>(), f.onHistory(history, me.id, visible = false, now = now + 10))
        assertEquals(now - 50, saved.value)
    }
}
