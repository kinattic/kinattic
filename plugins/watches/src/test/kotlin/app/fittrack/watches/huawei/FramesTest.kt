// SPDX-License-Identifier: AGPL-3.0-or-later
package app.fittrack.watches.huawei

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The byte strings are Gadgetbridge's own test vectors, or were worked out from them. */
class FramesTest {
    private val zero = ByteArray(16)

    @Test fun plainFrame() {
        val body = Tlv().put(3, "05060708".unhex()).encode()
        assertEquals("5a0009000102030405060708a4f0", Frames.encode(Message(1, 2, body)).single().hex())
    }

    @Test fun encryptedFrame() {
        val sealed = Crypto.encrypt(Tlv().put(3, "05060708".unhex()).encode(), zero, zero)
        val body = Tlv().byte(0x7C, 1).put(0x7D, zero).put(0x7E, sealed).encode()
        assertEquals("5a002a0001027c01017d10${"00".repeat(16)}7e103b89fc79d9055eed5235fe16a08a4d5393c7", Frames.encode(Message(1, 2, body)).single().hex())
    }

    @Test fun longMessagesAreSliced() {
        val body = Tlv().int(1, 0).int(2, 0).int(3, 0).int(4, 0).encode()
        val frames = Frames.encode(Message(1, 2, body), sliceSize = 0x10)
        assertEquals(listOf("5a000b010001020104000000000" + "2cc98", "5a000b02010400000000030400" + "00fad3", "5a000a030200000404000000003" + "7ca"), frames.map { it.hex() })
        val back = Frames.Reader().run { frames.flatMap { add(it) } }.single()
        assertArrayEquals(body, back.body)
    }

    @Test fun piecesOfFramesAreJoined() {
        val frame = "5a0007007f7f0102030440b6".unhex()
        val r = Frames.Reader()
        // Two frames cut in odd places, with noise in front.
        val bytes = byteArrayOf(1, 2) + frame + frame
        val got = bytes.toList().chunked(5).flatMap { r.add(it.toByteArray()) }
        assertEquals(2, got.size)
        assertEquals(0x7F, got[0].service)
        assertEquals("0304", Tlv.parse(got[1].body).bytes(1)!!.hex())
    }

    @Test fun damagedFrameIsSkipped() {
        val good = "5a0007007f7f0102030440b6".unhex()
        val bad = good.copyOf().also { it[8] = 9 }
        assertEquals(1, Frames.Reader().add(bad + good).size)
    }

    @Test fun longValuesTakeALongerLength() {
        val value = ByteArray(300) { it.toByte() }
        val bytes = Tlv().put(5, value).byte(6, 1).encode()
        assertEquals("05822c", bytes.copyOf(3).hex())
        assertArrayEquals(value, Tlv.parse(bytes).bytes(5))
        assertEquals(1, Tlv.parse(bytes + 0).int(6))
    }

    @Test fun counterMovesOnAndWraps() {
        val c = Crypto.Counter(0xFFFFFFFEL)
        assertEquals("ffffffff", c.next().copyOfRange(12, 16).hex())
        assertEquals("00000001", c.next().copyOfRange(12, 16).hex())
        assertTrue(!c.next().contentEquals(c.next()))
    }
}
