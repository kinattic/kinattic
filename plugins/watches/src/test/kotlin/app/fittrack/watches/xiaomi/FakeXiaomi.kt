// SPDX-License-Identifier: AGPL-3.0-or-later
package app.fittrack.watches.xiaomi

import app.fittrack.watches.PretendDevice
import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * A pretend Xiaomi watch on classic Bluetooth: the other side of the protocol as Gadgetbridge knows it (framing of
 * the older and the newer watches, the login with the auth key, encrypted commands, file lists, files in pieces and
 * live heart rate), so the plugin can be tried without one. Its encryption is written here from the standards, not
 * taken from the plugin.
 */
class FakeXiaomi(
    val authKey: ByteArray = AUTH_KEY.unhex(),
    /** The newer frames (Watch S5 and later); false for the older ones. */
    private val v2: Boolean = true,
    /** Says nothing at all. */
    private val silent: Boolean = false,
    /** Leaves the phone's data frame with this number without an ack, once, as if it got lost. */
    private val lose: Int? = null,
    private val model: String = "Xiaomi Watch S5 46mm",
    /** Bytes of a piece of a file. */
    private val piece: Int = 300,
) : PretendDevice {
    override val outbox = ArrayDeque<ByteArray>()

    private val watchNonce = ByteArray(16) { (0x30 + it).toByte() }
    private var phoneNonce: ByteArray? = null
    private var decKey = ByteArray(0)
    private var encKey = ByteArray(0)
    private var decNonce = ByteArray(0)
    private var encNonce = ByteArray(0)
    private var keys = false

    var loggedIn = false
        private set
    var refused = 0
        private set
    /** What didn't follow the rules: wrong sums, numbers out of order, encrypted commands before the login and so on. */
    val rejected = ArrayList<String>()
    var sessionStarted = false
        private set
    var companion: Map<Int, List<Any>>? = null
        private set
    var clock: Map<Int, List<Any>>? = null
        private set
    var user: Map<Int, List<Any>>? = null
        private set
    var battery = 71
    val heartModes = ArrayList<Int>()
    /** Notifications it shows (the fields of each) and the package and number of each it took away. */
    val notes = ArrayList<Map<Int, List<Any>>>()
    val dismissed = ArrayList<Pair<String, Int>>()
    val requested = ArrayList<String>()
    val acked = ArrayList<String>()
    /** Data frames of the phone that arrived, twice if sent again. */
    val frames = ArrayList<Int>()
    /** Numbers of the watch's own data frames the phone has not acknowledged. */
    val unacked = sortedSetOf<Int>()

    /** What it has: today's list and the older one, by the 7 bytes of their id. */
    val today = LinkedHashMap<String, ByteArray>()
    val past = LinkedHashMap<String, ByteArray>()

    private val rx = ByteArrayOutputStream()
    private var nextIn = 0
    private var seqOut = 0
    private var lost = false
    private var counterIn = 0

    override fun receive(p: ByteArray) = receive("socket", p)

    override fun receive(at: String, p: ByteArray) {
        if (at != "socket") { rejected += "written to $at"; return }
        if (silent) return
        rx.write(p)
        var buf = rx.toByteArray()
        while (true) {
            val used = take(buf)
            if (used == 0) break
            buf = buf.copyOfRange(used, buf.size)
        }
        rx.reset(); rx.write(buf)
    }

    /** Live heart rate, as the watch sends it while the phone asked for it. */
    fun beat(bpm: Int) = send(PROTO, command(8, 47, 10 to msg(39 to msg(1 to 120, 4 to bpm))))

    // ---- frames ----

    private fun take(b: ByteArray): Int {
        if (b.isEmpty()) return 0
        return if ((b[0].toInt() and 255) == 0xBA) takeV1(b) else if ((b[0].toInt() and 255) == 0xA5) takeV2(b) else { rejected += "rubbish %02x".format(b[0]); 1 }
    }

    private fun takeV1(b: ByteArray): Int {
        if (b.size < 11) return 0
        val length = le(b, 5, 2)
        val size = length + 8
        if (b.size < size) return 0
        if (b[1] != 0xDC.toByte() || b[2] != 0xFE.toByte() || b[size - 1] != 0xEF.toByte()) { rejected += "v1 frame"; return size }
        val channel = b[3].toInt() and 15
        val type = b[9].toInt() and 255
        var payload = b.copyOfRange(10, size - 1)
        if (channel == 0) {
            // Which frames: 2 and up means the newer ones.
            sendV1(0, 0, byteArrayOf(if (v2) 2 else 1, 0))
            return size
        }
        if (v2) { rejected += "v1 frame after the version"; return size }
        if (channel != 2) { rejected += "v1 channel $channel"; return size }
        if (type == 1) {
            if (!loggedIn) { rejected += "encrypted before the login"; return size }
            val counter = le(payload, 0, 2)
            if (counter != ((counterIn + 1) and 0xFFFF)) rejected += "counter $counter after $counterIn"
            counterIn = counter
            payload = ccmDecrypt(encKey, encNonce + ByteArray(4) + le32(counter.toLong()), payload.copyOfRange(2, payload.size))
                ?: run { rejected += "v1 tag"; return size }
        } else if (type != 2) { rejected += "v1 type $type"; return size }
        command(payload, type == 2)
        return size
    }

    private fun takeV2(b: ByteArray): Int {
        if (b.size < 8) return 0
        val length = le(b, 4, 2)
        val size = length + 8
        if (b.size < size) return 0
        if (b[1] != 0xA5.toByte()) { rejected += "v2 frame"; return size }
        val type = b[2].toInt() and 15
        val seq = b[3].toInt() and 255
        val payload = b.copyOfRange(8, size)
        if (length > 0 && crc16(payload) != le(b, 6, 2)) { rejected += "v2 sum of $seq"; return size }
        if (!v2) { rejected += "v2 frame to an older watch"; return size }
        when (type) {
            1 -> unacked.removeAll { it <= seq }
            2 -> {
                if (!payload.contentEquals(SESSION)) rejected += "session config ${payload.hex()}"
                sessionStarted = true
                write(frame(2, 0, byteArrayOf(2) + SESSION.copyOfRange(1, SESSION.size)))
            }
            3 -> {
                frames += seq
                if (seq == lose && !lost) { lost = true; return size }
                if (seq != nextIn) { rejected += "frame $seq, expected $nextIn"; write(frame(0, nextIn, ByteArray(0))); return size }
                nextIn = (nextIn + 1) and 255
                write(frame(1, seq, ByteArray(0)))
                val channel = payload[0].toInt() and 15
                val opcode = payload[1].toInt()
                var data = payload.copyOfRange(2, payload.size)
                if (channel != 1) { rejected += "v2 channel $channel"; return size }
                if (opcode == 2) {
                    if (!loggedIn) { rejected += "encrypted before the login"; return size }
                    data = ctr(encKey, data)
                }
                command(data, opcode == 1)
            }
            else -> rejected += "v2 type $type"
        }
        return size
    }

    private fun frame(type: Int, seq: Int, payload: ByteArray): ByteArray =
        byteArrayOf(0xA5.toByte(), 0xA5.toByte(), type.toByte(), seq.toByte()) + le16(payload.size) + le16(if (payload.isEmpty()) 0 else crc16(payload)) + payload

    private fun sendV1(channel: Int, type: Int, payload: ByteArray) {
        val body = if (type == 1) ccmEncrypt(decKey, decNonce + ByteArray(8), payload) else payload
        write(byteArrayOf(0xBA.toByte(), 0xDC.toByte(), 0xFE.toByte(), channel.toByte(), 0x80.toByte()) + le16(body.size + 3) + byteArrayOf(2, 0, type.toByte()) + body + byteArrayOf(0xEF.toByte()))
    }

    /** To the phone on [channel] ([PROTO], [AUTH] or [ACTIVITY]). */
    private fun send(channel: Int, payload: ByteArray) {
        val encrypted = channel != AUTH
        if (v2) {
            val raw = if (channel == ACTIVITY) 5 else 1
            val data = if (encrypted) ctr(decKey, payload) else payload
            unacked += seqOut
            write(frame(3, seqOut, byteArrayOf(raw.toByte(), if (encrypted) 2 else 1) + data))
            seqOut = (seqOut + 1) and 255
        } else sendV1(if (channel == ACTIVITY) 3 else 1, if (encrypted) 1 else 2, payload)
    }

    /** The serial port hands bytes over in pieces of any size: here in two. */
    private fun write(b: ByteArray) {
        val half = b.size / 2
        if (half > 0) outbox += b.copyOfRange(0, half)
        outbox += b.copyOfRange(half, b.size)
    }

    // ---- commands ----

    private fun command(bytes: ByteArray, plain: Boolean) {
        val c = read(bytes)
        val type = c.int(1)
        val sub = c.int(2)
        if (type == 1) { auth(sub, c); return }
        if (plain) { rejected += "plain command $type/$sub"; return }
        when (type to sub) {
            2 to 1 -> send(PROTO, command(2, 1, 4 to msg(2 to msg(1 to msg(1 to battery, 2 to 1)))))
            2 to 2 -> send(PROTO, command(2, 2, 4 to msg(3 to msg(1 to "123456/00001", 2 to "2.1.0.58", 3 to "N66", 4 to model))))
            2 to 3 -> clock = read(c.bytes(4)!!).let { read(it.bytes(4)!!) }
            8 to 0 -> user = read(read(c.bytes(10)!!).bytes(1)!!)
            8 to 1 -> send(PROTO, command(8, 1, 10 to msg(2 to today.keys.joinToString("").unhex())))
            8 to 2 -> send(PROTO, command(8, 2, 10 to msg(2 to past.keys.joinToString("").unhex())))
            8 to 3 -> file(read(c.bytes(10)!!).bytes(2)!!.hex())
            8 to 5 -> read(c.bytes(10)!!).bytes(3)!!.hex().let { acked += it; today.remove(it); past.remove(it) }
            7 to 0 -> notes += read(read(read(c.bytes(9)!!).bytes(3)!!).bytes(1)!!)
            7 to 1 -> read(read(read(c.bytes(9)!!).bytes(4)!!).bytes(1)!!).let { dismissed += it.text(2)!! to it.int(1) }
            8 to 45 -> heartModes += 1
            8 to 46 -> heartModes += 0
            else -> rejected += "command $type/$sub"
        }
    }

    private fun auth(sub: Int, c: Map<Int, List<Any>>) {
        val a = read(c.bytes(3) ?: ByteArray(0))
        when (sub) {
            26 -> {
                val nonce = read(a.bytes(30)!!).bytes(1)!!
                phoneNonce = nonce
                derive(nonce)
                send(AUTH, command(1, 26, 3 to msg(31 to msg(1 to watchNonce, 2 to hmac(decKey, watchNonce + nonce)))))
            }
            27 -> {
                val confirm = read(a.bytes(32)!!)
                val nonces = hmac(encKey, phoneNonce!! + watchNonce)
                val info = ccmDecrypt(encKey, encNonce + ByteArray(4) + le32(0), confirm.bytes(2)!!)
                if (!nonces.contentEquals(confirm.bytes(1)) || info == null) {
                    refused++
                    send(AUTH, command(1, 24, 3 to msg(8 to 1)))
                    return
                }
                companion = read(info)
                loggedIn = true
                send(AUTH, command(1, 27))
            }
            else -> rejected += "auth $sub"
        }
    }

    private fun derive(nonce: ByteArray) {
        val key = hmac(nonce + watchNonce, authKey)
        val out = ByteArrayOutputStream()
        var tmp = ByteArray(0)
        var n = 1
        while (out.size() < 64) { tmp = hmac(key, tmp + "miwear-auth".toByteArray() + byteArrayOf(n.toByte())); out.write(tmp); n++ }
        val all = out.toByteArray()
        decKey = all.copyOfRange(0, 16); encKey = all.copyOfRange(16, 32)
        decNonce = all.copyOfRange(32, 36); encNonce = all.copyOfRange(36, 40)
        keys = true
    }

    private fun file(id: String) {
        requested += id
        val data = today[id] ?: past[id] ?: run { rejected += "unknown file $id"; return }
        val pieces = data.toList().chunked(piece).map { it.toByteArray() }
        pieces.forEachIndexed { i, p -> send(ACTIVITY, le16(pieces.size) + le16(i + 1) + p) }
    }

    companion object {
        const val AUTH_KEY = "0123456789abcdef0123456789abcdef"
        private const val PROTO = 1
        private const val AUTH = 2
        private const val ACTIVITY = 3
        private val SESSION = byteArrayOf(1, 1, 3, 0, 1, 0, 0, 2, 2, 0, 0, 0xFC.toByte(), 3, 2, 0, 0x20, 0, 4, 2, 0, 0x10, 0x27)

        fun le(b: ByteArray, at: Int, n: Int): Int { var v = 0; for (i in n - 1 downTo 0) v = v * 256 + (b[at + i].toInt() and 255); return v }
        fun le16(v: Int) = byteArrayOf(v.toByte(), (v shr 8).toByte())
        fun le32(v: Long) = byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte())

        fun hmac(key: ByteArray, data: ByteArray): ByteArray = Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(key, "HmacSHA256")); doFinal(data) }
        private fun aes(key: ByteArray, block: ByteArray): ByteArray = Cipher.getInstance("AES/ECB/NoPadding").run { init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES")); doFinal(block) }
        fun ctr(key: ByteArray, data: ByteArray): ByteArray = if (data.isEmpty()) data else
            Cipher.getInstance("AES/CTR/NoPadding").run { init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(key)); doFinal(data) }

        /** CCM (RFC 3610), with a tag of [tagSize] bytes and optional associated data. */
        fun ccmEncrypt(key: ByteArray, nonce: ByteArray, plain: ByteArray, tagSize: Int = 4, aad: ByteArray = ByteArray(0)): ByteArray {
            val tag = ccmMac(key, nonce, plain, tagSize, aad)
            return ccmCtr(key, nonce, plain) + ByteArray(tagSize) { (tag[it].toInt() xor ccmBlock(key, nonce, 0)[it].toInt()).toByte() }
        }

        fun ccmDecrypt(key: ByteArray, nonce: ByteArray, sealed: ByteArray, tagSize: Int = 4, aad: ByteArray = ByteArray(0)): ByteArray? {
            if (sealed.size < tagSize) return null
            val plain = ccmCtr(key, nonce, sealed.copyOfRange(0, sealed.size - tagSize))
            val expect = ccmEncrypt(key, nonce, plain, tagSize, aad)
            return if (expect.contentEquals(sealed)) plain else null
        }

        private fun ccmBlock(key: ByteArray, nonce: ByteArray, i: Int): ByteArray {
            val l = 15 - nonce.size
            val a = ByteArray(16)
            a[0] = (l - 1).toByte()
            nonce.copyInto(a, 1)
            for (k in 0 until l) a[15 - k] = (i shr (8 * k)).toByte()
            return aes(key, a)
        }

        private fun ccmCtr(key: ByteArray, nonce: ByteArray, data: ByteArray) =
            ByteArray(data.size) { (data[it].toInt() xor ccmBlock(key, nonce, it / 16 + 1)[it % 16].toInt()).toByte() }

        private fun ccmMac(key: ByteArray, nonce: ByteArray, plain: ByteArray, tagSize: Int, aad: ByteArray): ByteArray {
            val l = 15 - nonce.size
            val b0 = ByteArray(16)
            b0[0] = ((if (aad.isNotEmpty()) 64 else 0) + 8 * ((tagSize - 2) / 2) + (l - 1)).toByte()
            nonce.copyInto(b0, 1)
            for (k in 0 until l) b0[15 - k] = (plain.size shr (8 * k)).toByte()
            var x = aes(key, b0)
            fun absorb(data: ByteArray) {
                for (at in data.indices step 16) {
                    val block = ByteArray(16); data.copyInto(block, 0, at, minOf(data.size, at + 16))
                    x = aes(key, ByteArray(16) { (x[it].toInt() xor block[it].toInt()).toByte() })
                }
            }
            if (aad.isNotEmpty()) absorb(le16(aad.size).reversedArray() + aad)
            absorb(plain)
            return x.copyOf(tagSize)
        }

        /** CRC-16/ARC. */
        fun crc16(b: ByteArray): Int {
            var crc = 0
            for (x in b) { crc = crc xor (x.toInt() and 255); repeat(8) { crc = if (crc and 1 != 0) (crc ushr 1) xor 0xA001 else crc ushr 1 } }
            return crc
        }

        // ---- protocol buffers, as little as the pretend watch needs ----

        private fun varint(v: Long): ByteArray { val out = ByteArrayOutputStream(); var x = v; do { val low = (x and 127).toInt(); x = x ushr 7; out.write(if (x != 0L) low or 128 else low) } while (x != 0L); return out.toByteArray() }

        /** A message of fields: numbers, text or bytes (nested messages are bytes too). */
        fun msg(vararg fields: Pair<Int, Any>): ByteArray {
            val out = ByteArrayOutputStream()
            for ((n, v) in fields) when (v) {
                is Int -> { out.write(varint(n * 8L)); out.write(varint(v.toLong())) }
                is String -> { val t = v.toByteArray(); out.write(varint(n * 8L + 2)); out.write(varint(t.size.toLong())); out.write(t) }
                is ByteArray -> { out.write(varint(n * 8L + 2)); out.write(varint(v.size.toLong())); out.write(v) }
                else -> error("field $n: $v")
            }
            return out.toByteArray()
        }

        fun command(type: Int, sub: Int, vararg more: Pair<Int, Any>) = msg(1 to type, 2 to sub, *more)

        /** Fields to values: Long for numbers and fixed sizes, ByteArray for the rest. */
        fun read(b: ByteArray): Map<Int, List<Any>> {
            val out = LinkedHashMap<Int, MutableList<Any>>()
            var at = 0
            fun varint(): Long { var v = 0L; var shift = 0; while (true) { val x = b[at++].toInt() and 255; v = v or ((x and 127).toLong() shl shift); shift += 7; if (x < 128) return v } }
            while (at < b.size) {
                val tag = varint()
                val v: Any = when ((tag and 7).toInt()) {
                    0 -> varint()
                    2 -> { val n = varint().toInt(); b.copyOfRange(at, at + n).also { at += n } }
                    5 -> le(b, at, 4).toLong().also { at += 4 }
                    1 -> b.copyOfRange(at, at + 8).also { at += 8 }
                    else -> error("type ${tag and 7}")
                }
                out.getOrPut((tag shr 3).toInt()) { ArrayList() } += v
            }
            return out
        }

        fun Map<Int, List<Any>>.int(n: Int) = (this[n]?.firstOrNull() as? Long)?.toInt() ?: -1
        fun Map<Int, List<Any>>.bytes(n: Int) = this[n]?.firstOrNull() as? ByteArray
        fun Map<Int, List<Any>>.text(n: Int) = bytes(n)?.let { String(it) }

        /** A whole file as the watch keeps it: id, a zero, the content and the CRC-32 of all that. */
        fun file(id: ByteArray, content: ByteArray): ByteArray {
            val all = id + byteArrayOf(0) + content
            return all + le32(CRC32().apply { update(all) }.value)
        }

        /** The 7 bytes of an id: time, time zone in quarter hours, version, and type, subtype and detail in one byte. */
        fun id(time: Long, type: Int, subtype: Int, detail: Int, version: Int, zone: Int = 4): ByteArray =
            le32(time) + byteArrayOf(zone.toByte(), version.toByte(), ((type shl 7) or (subtype shl 2) or detail).toByte())
    }
}

internal fun ByteArray.hex(): String = joinToString("") { "%02x".format(it) }
internal fun String.unhex(): ByteArray = filterNot { it.isWhitespace() }.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
