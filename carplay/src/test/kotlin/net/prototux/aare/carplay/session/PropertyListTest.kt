package net.prototux.aare.carplay.session

import kotlin.random.Random
import net.prototux.aare.carplay.accessory.hex
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PropertyListTest {
    /** Written by Python's plistlib. */
    private val foreign = hex("62706c6973743030de0102030405060708090a0b0c0d0e0f101112131415161718191a2033546e616d65547769646554706f727453626967536e6567526f6e536f66665366707354757569645469636f6e6100f6546c697374546d616e7955656d70747955526164696f110768119c4013000001000000000013fffffffffffffffb090823404df851eb851eb851304f1014000102030405060708090a0b0c0d0e0f1011121366004e00e4006d006500202603a31b1c1d10015374776fd11e1f5574687265651003af1014211b221f232425262728292a2b2c2d2e2f30313210001002100410051006100710081009100a100b100c100d100e100f1010101110121013d000080025002a002f00340038003c003f00430047004c005100540059005e0064006a006d00700079008200830084008d008f00a600b300b700b900bd00c000c600c800df00e100e300e500e700e900eb00ed00ef00f100f300f500f700f900fb00fd00ff010101030000000000000201000000000000003400000000000000000000000000000104")

    @Test
    fun aListFromAnotherWriter() {
        val d = PropertyList.decode(foreign)!!
        assertEquals("Radio", d.string("name")); assertEquals(1896, d.int("wide")); assertEquals(40_000, d.int("port")); assertEquals(1L shl 40, d.long("big")); assertEquals(-5, d.int("neg"))
        assertEquals(true, d.bool("on")); assertEquals(false, d.bool("off")); assertEquals(59.94, d.double("fps")!!, 0.0); assertEquals("0", d.string("uuid"))
        assertArrayEquals(ByteArray(20) { it.toByte() }, d.bytes("icon")); assertEquals("Näme ☃", d.string("ö"))
        assertEquals(listOf(1L, "two", mapOf("three" to 3L)), d.raw("list")); assertEquals(List(20) { it.toLong() }, d.raw("many")); assertEquals("{}", d.dict("empty")!!.shape())
    }

    @Test
    fun whatIsWrittenIsRead() {
        val map = mapOf("type" to "modesChanged", "params" to mapOf("resources" to listOf(mapOf("resourceID" to 1, "entity" to 1)), "volume" to -20.5, "scale" to 0.5f, "data" to ByteArray(300) { it.toByte() }, "reason" to "é", "long" to "x".repeat(70_000), "on" to true))
        val d = PropertyList.decode(PropertyList.encode(map))!!
        assertEquals("modesChanged", d.string("type"))
        val p = d.dict("params")!!
        assertEquals(1, p.dicts("resources").single().int("resourceID")); assertEquals(-20.5, p.double("volume")!!, 0.0); assertEquals(0.5, p.double("scale")!!, 0.0)
        assertArrayEquals(ByteArray(300) { it.toByte() }, p.bytes("data")); assertEquals("é", p.string("reason")); assertEquals(70_000, p.string("long")!!.length); assertEquals(true, p.bool("on"))
    }

    @Test
    fun theRootComesFirst() = assertEquals(0xD1, PropertyList.encode(mapOf("a" to 1))[8].toInt() and 0xFF)

    /** Some receivers read the sign of short numbers. */
    @Test
    fun numbersStayPositiveHoweverTheyAreRead() {
        // After the dictionary's three bytes and the key's two comes the number: 0x10, 11, 12 or 13.
        fun size(v: Long) = 1 shl (PropertyList.encode(mapOf("a" to v))[8 + 3 + 2].toInt() and 0xF)
        assertEquals(1, size(127)); assertEquals(2, size(128)); assertEquals(2, size(32_767)); assertEquals(4, size(32_768)); assertEquals(8, size(1L shl 31)); assertEquals(8, size(-1))
        for (v in listOf(0L, 127, 128, 255, 256, 32_767, 32_768, 65_535, 1L shl 31, Long.MAX_VALUE, -1, Long.MIN_VALUE)) assertEquals(v, PropertyList.decode(PropertyList.encode(mapOf("a" to v)))!!.long("a"))
    }

    @Test
    fun manyItems() {
        val d = PropertyList.decode(PropertyList.encode(mapOf("l" to List(1000) { "item $it" })))!!
        assertEquals("item 999", d.strings("l").last())
    }

    @Test
    fun oldCarsMixUpTheKinds() {
        val d = Dict(mapOf("w" to "800", "hex" to "0x40", "on" to 1L, "off" to "false", "n" to 60.0, "t" to 7L, "bad" to "wide"))
        assertEquals(800, d.int("w")); assertEquals(64, d.int("hex")); assertEquals(true, d.bool("on")); assertEquals(false, d.bool("off")); assertEquals(60, d.int("n")); assertEquals("7", d.string("t"))
        assertNull(d.int("bad")); assertNull(d.int("none")); assertNull(d.bytes("w")); assertEquals(0, d.dicts("w").size)
    }

    @Test
    fun nothingPrivateInTheShape() {
        assertEquals("{ssid text, key 3 bytes, list [number] x2}", Dict(mapOf("ssid" to "Home", "key" to ByteArray(3), "list" to listOf(1L, 2L))).shape())
    }

    /** Damaged ones are refused, and never end in an error or a loop. */
    @Test
    fun damagedLists() {
        assertNull(PropertyList.decode(ByteArray(0))); assertNull(PropertyList.decode("bplist00".toByteArray())); assertNull(PropertyList.decode(ByteArray(200)))
        val random = Random(1)
        repeat(20_000) { val b = foreign.copyOf(); repeat(1 + random.nextInt(4)) { b[random.nextInt(b.size)] = random.nextInt().toByte() }; PropertyList.decode(b) }
        repeat(foreign.size) { PropertyList.decode(foreign.copyOf(it)) }
    }

    /** A list that holds itself, and one where each level uses the next one many times. */
    @Test
    fun listsThatNeverEnd() {
        fun built(items: List<ByteArray>): ByteArray {
            var at = 8; val offsets = items.map { i -> at.also { at += i.size } }
            return "bplist00".toByteArray() + items.fold(ByteArray(0)) { a, b -> a + b } + offsets.map { it.toByte() } + hex("00 00 00 00 00 00 01 01") + ByteArray(7) + items.size.toByte() + ByteArray(8) + ByteArray(7) + at.toByte()
        }
        assertNull(PropertyList.decode(built(listOf(hex("D1 01 00"), hex("51 61")))))
        val levels = (1..12).map { n -> ByteArray(1) { 0xAE.toByte() } + ByteArray(14) { (n + 2).toByte() } }
        assertNull(PropertyList.decode(built(listOf(hex("D1 01 02"), hex("51 61")) + levels + hex("09"))))
    }

    @Test
    fun onlyDictionaries() { assertTrue(PropertyList.decode(PropertyList.encode(emptyMap())) != null) }
}
