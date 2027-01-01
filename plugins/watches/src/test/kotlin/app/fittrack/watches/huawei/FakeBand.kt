// SPDX-License-Identifier: AGPL-3.0-or-later
package app.fittrack.watches.huawei

import app.fittrack.watches.PretendDevice

/**
 * A pretend band: the other side of the protocol, so login, sync and live heart rate can be tried
 * without one. It checks what a band checks and stays silent where a band would.
 */
class FakeBand(
    private val address: String = "AA:BB:CC:DD:EE:FF",
    private val version: Int = 1,
    private val support: Int = 0,
    private val algo: Int = 0,
    private val loginType: Int = 2,
    private val slice: Int = 0xF4,
    /** Notifications no longer than this. */
    private val mtu: Int = 20,
) : PretendDevice {
    override val outbox = ArrayDeque<ByteArray>()
    private val reader = Frames.Reader()
    private val nonce = Crypto.random(16)
    private val pin = Crypto.random(16)
    private var phoneNonces = ByteArray(0)
    /** The key a phone left, by its serial. */
    val bonds = HashMap<String, ByteArray>()
    var bondings = 0
    private var serial = ""
    private var secured = false
    val asked = ArrayList<String>()
    /** The last values that came with each command. */
    val told = HashMap<String, String>()

    var minutes: List<Tlv> = emptyList()
    var sleep: List<Tlv> = emptyList()
    var workouts: List<Tlv> = emptyList()
    var totals: Map<Int, Tlv> = emptyMap()
    var samples: Map<Pair<Int, Int>, Tlv> = emptyMap()
    var gps: ByteArray? = null
    var live = false
    var today: Pair<Int, Int>? = null
    /** The two all-day switches: measuring in intervals, and every second. */
    var intervals = false
    /** Fitness commands it leaves out when asked what it can do. */
    val unlisted = HashSet<Int>()
    val refuses = HashSet<Pair<Int, Int>>()
    val silent = HashSet<Pair<Int, Int>>()
    var always = false
    /** The notifications it was sent, and whether it was told to show them. */
    val notes = ArrayList<Tlv>()
    var notesOn = false
    /** The longest text it shows, as it says when asked. */
    var noteLength = 250

    /** What it says to each position of the phone. */
    var gpsAnswer = 100000

    private val lite get() = support != 0

    override fun receive(bytes: ByteArray) { reader.add(bytes).forEach(::handle) }

    private fun handle(m: Message) {
        var t = Tlv.parse(m.body)
        if (secured && 0x7E in t) t = Tlv.parse(Crypto.decrypt(t.bytes(0x7E)!!, bonds.getValue(serial), t.bytes(0x7D)!!, gcm = support == 4))
        else if (m.service != 1 || m.command !in setOf(1, 0x0E, 0x0F, 0x13, 0x2C, 0x33)) return
        asked += "%02x/%02x".format(m.service, m.command)
        told[asked.last()] = t.toString()
        if (m.service to m.command in silent) return
        val a = answer(m.service, m.command, t) ?: return
        push(m.service, m.command, a)
        if (m.service == 1 && m.command == 0x0F && serial in bonds && !lite) secured = true
        if (m.service == 1 && m.command == 0x0E) secured = true
    }

    /** Sends something, encrypted once logged in. */
    fun push(service: Int, command: Int, values: Tlv) = pushRaw(service, command, values.encode())

    private fun pushRaw(service: Int, command: Int, plain: ByteArray) {
        val body = if (!secured) plain else Crypto.random(16).let { iv ->
            Tlv().byte(0x7C, 1).put(0x7D, iv).put(0x7E, Crypto.encrypt(plain, bonds.getValue(serial), iv, gcm = support == 4)).encode()
        }
        Frames.encode(Message(service, command, body), slice).forEach { f -> f.toList().chunked(mtu).forEach { outbox += it.toByteArray() } }
    }

    private fun proof(p: Crypto.Proof) = when {
        !lite -> Crypto.proof(p, version, phoneNonces)
        else -> Crypto.liteProof(p, version, algo, if (version == 2) bonds.values.first() else pin, phoneNonces)
    }

    private fun answer(service: Int, command: Int, t: Tlv): Tlv? = when (service to command) {
        1 to 0x01 -> Tlv().byte(1, 2).short(2, slice).short(3, 0xF4).short(4, 10).put(5, byteArrayOf(0, version.toByte()) + nonce).byte(7, support).byte(8, algo).byte(9, 0)
        1 to 0x33 -> Tlv().byte(2, loginType)
        1 to 0x2C -> Crypto.random(16).let { iv -> Tlv().put(1, Crypto.encrypt(pin, Crypto.digestSecret(version), iv)).put(2, iv) }
        1 to 0x13 -> {
            phoneNonces = nonce + t.bytes(2)!!.copyOfRange(2, 18)
            if (t.bytes(1)!!.contentEquals(proof(Crypto.Proof.CHALLENGE))) Tlv().put(1, proof(Crypto.Proof.RESPONSE)) else Tlv().int(0x7F, 1)
        }
        1 to 0x0F -> { serial = String(t.bytes(3)!!); Tlv().byte(1, if (serial in bonds) 1 else 0).int(9, 41) }
        1 to 0x0E -> {
            bondings++
            val wrap = if (lite) proof(Crypto.Proof.CHALLENGE).copyOf(16) else Crypto.wrappingKey(version, address)
            bonds[String(t.bytes(5)!!)] = Crypto.decrypt(t.bytes(6)!!, wrap, t.bytes(7)!!)
            Tlv().byte(2, 0)
        }
        1 to 0x07 -> Tlv().text(7, "1.0.0.76").text(9, "SN123").text(0x0A, "TIA-B09")
        1 to 0x02 -> Tlv().put(2, ByteArray(t.bytes(1)!!.size) { 1 })
        1 to 0x03 -> t.list(0x81)!!.let { q -> Tlv().list(0x81, Tlv().byte(2, q.int(2)!!).put(4, ByteArray(q.bytes(3)!!.size) { i -> if (q.int(2) == 7 && q.bytes(3)!![i].toInt() in unlisted) 0 else 1 })) }
        1 to 0x08 -> Tlv().byte(1, 77)
        // Walking and running are counted apart.
        7 to 0x03 -> today?.let { (walked, ran) -> Tlv().list(0x81, Tlv().byte(2, 1).list(0x83, Tlv().byte(4, 1).int(5, walked).short(6, 30).int(7, 900)).list(0x83, Tlv().byte(4, 2).int(5, ran))) } ?: Tlv().int(0x7F, 100001)
        7 to 0x0A -> count(minutes.size)
        7 to 0x0B -> Tlv().list(0x81, minutes[t.list(0x81)!!.int(2)!!])
        7 to 0x0C -> count(sleep.size)
        7 to 0x0D -> Tlv().list(0x81, sleep[t.list(0x81)!!.int(2)!!])
        0x17 to 0x07 -> Tlv().list(0x81, Tlv().short(2, workouts.size).also { box -> workouts.forEach { box.list(0x85, it) } })
        0x17 to 0x08 -> totals[t.list(0x81)!!.int(2)!!]?.let { Tlv().list(0x81, it) } ?: Tlv().int(0x7F, 100001)
        0x17 to 0x0A -> t.list(0x81)!!.let { q -> Tlv().list(0x81, samples.getValue(q.int(2)!! to q.int(3)!!)) }
        7 to 0x17 -> { intervals = t.int(1) == 1; Tlv().int(0x7F, 100000) }
        7 to 0x1C -> { always = t.int(1) == 1; Tlv().int(0x7F, 100000) }
        0x19 to 0x01 -> { live = t.int(1) == 1; null }
        2 to 0x01 -> { notes += t; Tlv().int(0x7F, 100000) }
        2 to 0x02 -> Tlv().list(0x81, Tlv().list(0x82, Tlv().list(0x90, Tlv().list(0x91, Tlv().byte(0x12, 1).byte(0x13, 2).short(0x14, noteLength)).list(0x91, Tlv().byte(0x12, 5).byte(0x13, 2).short(0x14, 20)))))
        2 to 0x04 -> { notesOn = t.list(0x81)?.int(2) == 1; Tlv().int(0x7F, 100000) }
        // Takes speed, altitude, latitude and longitude, and accuracy; one position per message (Band 4 Pro: unknown).
        0x18 to 0x01 -> Tlv().list(0x81, Tlv().byte(2, 0x95).byte(3, 1).byte(4, 1).byte(5, 1))
        0x18 to 0x02 -> null
        0x18 to 0x03 -> Tlv().int(0x7F, gpsAnswer)
        0x18 to 0x07 -> Tlv().int(0x7F, 100000)
        0x0A to 0x01 -> gps?.let { Tlv().list(0x8B, Tlv().list(0x8C, Tlv().short(9, 1).text(0x0D, "1_gps.bin;1_pdr.bin"))) } ?: Tlv().int(0x7F, 100001)
        0x0A to 0x02 -> Tlv().text(1, "v1").byte(2, 1).short(3, PACKET).short(4, BLOCK).short(5, 5)
        0x0A to 0x03 -> Tlv().int(2, gps!!.size)
        0x0A to 0x04 -> {
            push(service, command, Tlv().int(0x7F, 100000))
            val part = gps!!.copyOfRange(t.int(2)!!, t.int(2)!! + t.int(3)!!)
            part.toList().chunked(PACKET).forEachIndexed { i, p -> pushRaw(0x0A, 0x05, byteArrayOf(i.toByte()) + p.toByteArray()) }
            null
        }
        else -> Tlv().int(0x7F, if (service to command in refuses) 100001 else 100000)
    }

    private fun count(n: Int) = Tlv().list(0x81, Tlv().short(2, n))

    private companion object { const val PACKET = 100; const val BLOCK = 250 }
}

internal const val RESULT = 0x7F
