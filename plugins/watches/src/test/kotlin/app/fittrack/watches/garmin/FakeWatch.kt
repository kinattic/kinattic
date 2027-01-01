// SPDX-License-Identifier: AGPL-3.0-or-later
package app.fittrack.watches.garmin

import app.fittrack.shared.fit.GARMIN_EPOCH_S
import app.fittrack.shared.fit.Samples
import app.fittrack.watches.PretendDevice
import java.io.ByteArrayOutputStream
import java.util.zip.Deflater

/**
 * A pretend watch: the other side of the protocol, so pairing, copying files and live values can be tried
 * without one. It is written from what Gadgetbridge knows of real watches.
 */
internal class FakeWatch(
    private val multiLink: Boolean = true,
    /** The files on it: kind and content. */
    val files: MutableList<Pair<Int, ByteArray>> = ArrayList(),
    /** Copies files the newer way only. */
    private val newest: Boolean = false,
    private val packet: Int = 100,
) : PretendDevice {
    val said = ArrayList<Int>()
    val events = ArrayList<Int>()
    val downloads = ArrayList<Int>()
    var paused = false
    /** Counts packets of a file stream; those in here are lost once. */
    val lose = HashSet<Int>()
    var damage = false
    override val outbox = ArrayDeque<ByteArray>()
    private val reader = Cobs.Reader()
    private var handles = HashMap<Int, Int>()
    private var nextHandle = 1
    private val listedPages = 2

    /** What the phone said of its notifications: kind (0 new, 1 changed, 2 gone), category, count and number. */
    val noteUpdates = ArrayList<List<Long>>()
    /** What it sent when asked for the texts of a notification or the name of an app, put together. */
    val noteData = ArrayList<ByteArray>()
    /** The phone's answer to the wish for notifications: status, enabled, as asked. */
    var subscription: List<Int>? = null
    /** The longest message it shows. */
    var messageLength = 100
    private var arriving = ByteArrayOutputStream()
    private var arrivingCrc = 0

    fun subscribe() = say(NOTIFICATIONS) { u8(1).u8(0) }
    fun askAppName(app: String) = say(NOTE_CONTROL) { u8(1); app.toByteArray().forEach { u8(it.toInt() and 255) }; u8(0).u8(0) }

    override fun receive(p: ByteArray) {
        if (!multiLink) { reader.add(p).forEach(::frame); return }
        val first = p[0].toInt() and 0xff
        when {
            first == 0 -> manage(ByteReader(p, 1))
            first and 0x80 != 0 -> fileStream(p)
            first == handles[1] -> reader.add(p.copyOfRange(1, p.size)).forEach(::frame)
        }
    }

    override fun connect() { if (!multiLink) introduce() }

    private fun manage(r: ByteReader) {
        val type = r.u8()
        val client = r.u64()
        val service = r.u16()
        val extra = r.u8()
        fun reply(fill: ByteWriter.() -> Unit) { outbox += ByteWriter().u8(0).u8(type + 1).u64(client).apply(fill).toBytes() }
        when (type) {
            5 -> { handles.clear(); reply { u16(0).u8(0) } }
            0 -> {
                val file = service and 0xff == 0x18
                val handle = if (file) 0x82 else nextHandle++
                handles[service] = handle
                reply { u16(service).u8(0).u8(handle).u8(if (file) extra else 0) }
                if (service == 1) introduce()
            }
            2 -> { handles.remove(service); reply { u16(service).u8(extra).u8(0) } }
        }
    }

    fun live(service: Int, vararg bytes: Int) { handles[service]?.let { h -> outbox += byteArrayOf(h.toByte()) + ByteArray(bytes.size) { bytes[it].toByte() } } }
    fun isLive(service: Int) = service in handles

    private fun say(type: Int, fill: ByteWriter.() -> Unit = {}) {
        val body = ByteWriter().apply(fill).toBytes()
        val head = ByteWriter().u16(body.size + 6).u16(type).bytes(body).toBytes()
        val out = Cobs.encode(head + ByteWriter().u16(Crc.of(head)).toBytes())
        val most = packet - 1
        for (at in out.indices step most) {
            val piece = out.copyOfRange(at, minOf(at + most, out.size))
            outbox += if (multiLink) byteArrayOf(handles.getValue(1).toByte()) + piece else piece
        }
    }

    private fun introduce() = say(DEVICE_INFORMATION) { u16(150).u16(4432).u32(12345).u16(1905).u16(500).text("Forerunner 165").text("Forerunner").text("Forerunner 165") }

    fun finishedWorkout() = say(SYNCHRONIZATION) { u8(0).u8(8).u64(1L shl 21) }
    fun askTime() = say(CURRENT_TIME) { u32(77) }
    val times = ArrayList<Long>()

    private var sending: ByteArray? = null

    private fun directory() = ByteWriter().apply {
        u16(0).u8(0).u8(0).u16(0).u16(0).u32(0).u32(0)
        files.forEachIndexed { i, (type, data) -> u16(i + 1).u8(128).u8(type).u16(i).u8(0).u8(0).u32(data.size.toLong()).u32(Samples.T - GARMIN_EPOCH_S) }
        u16(99).u8(128).u8(2).u16(1).u16(0).u32(100).u32(0)
    }.toBytes()

    private fun piece(from: Int) {
        val data = sending!!
        if (from >= data.size) { sending = null; return }
        val chunk = data.copyOfRange(from, minOf(from + 300, data.size))
        val crc = Crc.of(data, 0, from + chunk.size)
        say(FILE_DATA) { u8(0).u16(if (damage) crc xor 1 else crc).u32(from.toLong()).bytes(chunk) }
    }

    private fun frame(f: ByteArray) {
        check(ByteReader(f).u16() == f.size && ByteReader(f, f.size - 2).u16() == Crc.of(f, 0, f.size - 2)) { "damaged message from the phone" }
        val r = ByteReader(f.copyOf(f.size - 2), 2)
        val type = r.u16()
        said += type
        when (type) {
            RESPONSE -> when (r.u16()) {
                DEVICE_INFORMATION -> say(CONFIGURATION) { u8(3).u8(255).u8(255).u8(255) }
                FILE_DATA -> { r.u8(); if (r.u8() == 0 && !paused) piece(r.u32().toInt()) else sending = null }
                CURRENT_TIME -> { r.u8(); while (r.left >= 4) times += r.u32() }
                NOTIFICATIONS -> subscription = listOf(r.u8(), r.u8(), r.u8())
            }
            NOTE_UPDATE -> {
                val note = listOf(r.u8().toLong(), r.u8().toLong().also { check(it == 18L) }, r.u8().toLong(), r.u8().toLong(), r.u32())
                noteUpdates += note.take(1) + note.drop(2)
                say(RESPONSE) { u16(type).u8(0) }
                // As a real watch does: app, title, message, its size and the date.
                if (note[0] != 2L) say(NOTE_CONTROL) { u8(0).u32(note[4]).u8(0).u8(1).u16(32).u8(3).u16(messageLength).u8(4).u8(5) }
            }
            NOTE_DATA -> {
                val size = r.u16(); val crc = r.u16(); val offset = r.u16(); val chunk = r.bytes(r.left)
                check(offset == arriving.size()) { "piece at $offset, expected ${arriving.size()}" }
                arrivingCrc = Crc.of(chunk, start = arrivingCrc)
                check(crc == arrivingCrc) { "wrong running checksum" }
                arriving.write(chunk)
                say(RESPONSE) { u16(type).u8(0).u8(0) }
                if (arriving.size() == size) { noteData += arriving.toByteArray(); arriving = ByteArrayOutputStream(); arrivingCrc = 0 }
            }
            DOWNLOAD_REQUEST -> {
                val index = r.u16()
                downloads += index
                val data = if (index == 0) directory() else files.getOrNull(index - 1)?.second.takeIf { !newest }
                say(RESPONSE) { u16(type).u8(0).u8(if (data == null) 1 else 0).u32(data?.size?.toLong() ?: 0) }
                if (data != null) { sending = data; if (!paused) piece(0) }
            }
            SYSTEM_EVENT -> { events += r.u8(); say(RESPONSE) { u16(type).u8(0) } }
            PROTOBUF_REQUEST -> protobuf(r)
            else -> say(RESPONSE) { u16(type).u8(0) }
        }
    }

    // ---- the newer way ----

    private var stream: ByteArray? = null
    private var out = 0
    private var acked = 0
    private var position = 0
    private var again = -1
    private var packets = ArrayList<ByteArray>()

    private fun protobuf(r: ByteReader) {
        val id = r.u16()
        r.u32(); r.u32()
        val smart = Proto.parse(r.bytes(r.u32().toInt()))
        say(RESPONSE) { u16(PROTOBUF_REQUEST).u8(0).u16(id).u32(0).u8(0).u8(0) }
        val answer = Proto.Writer()
        smart.message(DEVICE_STATUS)?.let { answer.message(DEVICE_STATUS) { message(3) { number(1, 1).number(2, 77) } } }
        val sync = smart.message(FILE_SYNC)
        if (sync != null && !newest) return
        sync?.message(9)?.let { ask ->
            val page = ask.number(1)?.toInt() ?: 0
            val skip = ask.number(2) ?: 0
            answer.message(FILE_SYNC) {
                message(10) {
                    if (page + 1 < listedPages) number(2, page + 1L) else number(3, files.size.toLong())
                    var named = page > 0
                    files.forEachIndexed { i, (type, data) ->
                        if (i % listedPages == page && i >= skip) message(4) {
                            message(1) { fixed64(1, i.toLong()).fixed64(2, 5) }
                            message(2) { number(1, 0); number(3, type.toLong()); bytes(2, "FIT_TYPE_$type".toByteArray()) }
                            number(3, data.size.toLong())
                        }
                        named = true
                    }
                    check(named || files.isEmpty())
                }
            }
        }
        sync?.message(1)?.let { ask ->
            stream = files[ask.message(1)!!.message(1)!!.number(1)!!.toInt()].second
            answer.message(FILE_SYNC) { message(2) { number(1, 0).number(3, 321) } }
        }
        val bytes = answer.toBytes()
        for (at in bytes.indices step CHUNK) {
            val part = bytes.copyOfRange(at, minOf(at + CHUNK, bytes.size))
            say(PROTOBUF_RESPONSE) { u16(id).u32(at.toLong()).u32(bytes.size.toLong()).u32(part.size.toLong()).bytes(part) }
        }
    }

    /** A stream that counts packets and repeats what the phone did not confirm. */
    private fun fileStream(p: ByteArray) {
        val ack = ((p[0].toInt() and 0x0f) shl 2) or ((p[1].toInt() and 0xff) shr 6)
        if (p.size > 2) {
            check(ByteReader(p, 4).u16() == 321) { "wrong file asked for" }
            val d = Deflater().apply { setInput(stream!!); finish() }
            val zipped = ByteArrayOutputStream()
            val some = ByteArray(4096)
            while (!d.finished()) zipped.write(some, 0, d.deflate(some))
            packets = arrayListOf(ByteArray(3))
            zipped.toByteArray().let { z -> for (at in z.indices step packet - 2) packets += z.copyOfRange(at, minOf(at + packet - 2, z.size)) }
            out = 0; acked = 0; position = 0; again = -1
        } else {
            val before = acked
            position += (ack - acked + 64) % 64
            acked = ack
            // The phone still waits for this one: once more from there, however often it says so.
            if (position < out && ack == before && position != again) { out = position; again = position }
        }
        while (out < packets.size && out - position < 16) {
            val n = out++
            if (lose.remove(n)) continue
            outbox += byteArrayOf((0x80 or (2 shl 4)).toByte(), ((1 shl 6) or (n % 64)).toByte()) + packets[n]
        }
        if (position == packets.size) { packets = ArrayList(); val service = handles.keys.first { it and 0xff == 0x18 }; handles.remove(service); outbox += ByteWriter().u8(0).u8(3).u64(2).u16(service).u8(0x82).u8(0).toBytes() }
    }
}

