package online.olilo.pubpab

import org.junit.Assert.assertEquals
import org.junit.Test

class BlockListTest {
    private fun peer(i: Int) = BlockedPeer("peer$i", "ชื่อ $i")

    @Test
    fun addMovesRepeatsToTheEndWithTheNewName() {
        var list = BlockList.add(emptyList(), peer(1))
        list = BlockList.add(list, peer(2))
        list = BlockList.add(list, BlockedPeer("peer1", "ชื่อใหม่"))
        assertEquals(listOf(peer(2), BlockedPeer("peer1", "ชื่อใหม่")), list)
    }

    @Test
    fun keepsTheNewestHundred() {
        val list = (1..120).fold(emptyList<BlockedPeer>()) { l, i -> BlockList.add(l, peer(i)) }
        assertEquals(BlockList.MAX, list.size)
        assertEquals(peer(21), list.first())
        assertEquals(peer(120), list.last())
    }

    @Test
    fun removeUnblocks() {
        val list = listOf(peer(1), peer(2), peer(3))
        assertEquals(listOf(peer(1), peer(3)), BlockList.remove(list, "peer2"))
        assertEquals(list, BlockList.remove(list, "nobody"))
    }

    @Test
    fun encodeDecodeRoundTrip() {
        val list = listOf(peer(1), BlockedPeer("peer2", "มี \"เครื่องหมาย\" , [แปลก]"))
        assertEquals(list, BlockList.decode(BlockList.encode(list)))
    }

    @Test
    fun decodeSurvivesBadData() {
        assertEquals(emptyList<BlockedPeer>(), BlockList.decode(null))
        assertEquals(emptyList<BlockedPeer>(), BlockList.decode(""))
        assertEquals(emptyList<BlockedPeer>(), BlockList.decode("{not json"))
        // ไม่มี id ข้ามไป, ไม่ใช่ object ข้ามไป, id ซ้ำเก็บอันหลัง
        val json = """[{"name":"x"},{"id":"a","name":"A"},5,{"id":"b"},{"id":"a","name":"A2"}]"""
        assertEquals(listOf(BlockedPeer("b", ""), BlockedPeer("a", "A2")), BlockList.decode(json))
        // เกิน 100 เก็บ 100 อันหลัง
        val many = (1..150).joinToString(",", "[", "]") { """{"id":"p$it","name":"n"}""" }
        assertEquals("p51", BlockList.decode(many).first().id)
    }
}
