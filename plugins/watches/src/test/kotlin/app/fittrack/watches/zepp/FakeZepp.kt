// SPDX-License-Identifier: AGPL-3.0-or-later
package app.fittrack.watches.zepp

import app.fittrack.watches.PretendDevice
import nodomain.freeyourgadget.gadgetbridge.util.ECDH_B163
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.zip.CRC32
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

/**
 * A pretend Zepp OS watch: the other side of the protocol as Gadgetbridge knows it, so pairing, the key exchange,
 * the encrypted chunks, fetching and live heart rate can be tried without one. Its key exchange is Gadgetbridge's own
 * (ECDH_B163.java), so it also checks the plugin's.
 */
class FakeZepp(
    val authKey: ByteArray = AUTH_KEY.unhex(),
    private val privateKey: ByteArray = ByteArray(24) { (0x40 + it).toByte() },
    private val random: ByteArray = ByteArray(16) { (0xA0 + it).toByte() },
    /** Bytes of a notification. */
    private val packet: Int = 100,
    /** Endpoints the watch wants encrypted. */
    private val encrypted: Set<Int> = setOf(HEART, BATTERY, NOTIFY),
    /** What it answers about its notifications, as an Active 2 does: version 5, no list, pictures and keys. */
    private val notifyCapabilities: ByteArray = byteArrayOf(2, 5, 0x64, 0, 1, 0, 1, 1, 1),
    /** Says nothing at all to the key exchange. */
    private val silent: Boolean = false,
    /** Has KinAttic's watch app already, as "id-version". */
    hasApp: Boolean = true,
    /** Bytes of the app it takes in one go, as it says when asked. */
    private val appChunk: Int = 1024,
    /** The error it gives when the app is to be installed: 0x47 no room, 0 none. */
    private val installError: Int = 0,
) : PretendDevice {
    override val outbox = ArrayDeque<ByteArray>()
    override val sent = ArrayDeque<Pair<String, ByteArray>>()

    var session: ByteArray? = null
        private set
    private var sequenceIn = 0L
    var loggedIn = false
        private set
    var refused = 0
        private set
    /** Messages that came unencrypted although the watch wants them encrypted, or with a wrong running number or sum. */
    val rejected = ArrayList<String>()
    val heartModes = ArrayList<Int>()
    var time: ByteArray? = null
        private set
    var battery = 64
    /** What was asked for and when: kind to the time asked from. */
    val fetches = ArrayList<Pair<Int, Long>>()
    /** Kind to 1 (copied, may forget) or 9 (keep). */
    val acks = ArrayList<Pair<Int, Int>>()
    val chunkAcks = ArrayList<Int>()
    /** What came for its notifications, after the question what it can show. */
    val notifications = ArrayList<ByteArray>()

    /** The apps on it, as the apps endpoint lists them. */
    val apps = if (hasApp) mutableListOf("%x-1.0.0".format(APP_ID)) else mutableListOf()
    /** The app that was installed, as it arrived. */
    var installed: ByteArray? = null
        private set
    private var appSize = 0
    private var appCrc = 0L
    private val appData = java.io.ByteArrayOutputStream()
    private var appAsked = 0
    /** What KinAttic's app on it heard from the phone, as JSON; and whether the phone answered its handshake. */
    val appHeard = ArrayList<String>()
    var appOpen = false
        private set

    /** What it has, by kind: blocks of data and when each begins. */
    val stored = HashMap<Int, MutableList<Pair<Long, ByteArray>>>()

    private var handleOut = 0
    private var incoming: Incoming? = null
    private var fetching: Pair<Int, Pair<Long, ByteArray>?>? = null

    private class Incoming(val handle: Int, val length: Int, val endpoint: Int, val secure: Boolean) { val data = java.io.ByteArrayOutputStream() }

    override fun receive(p: ByteArray) = receive("write", p)

    override fun receive(at: String, p: ByteArray) {
        when (at) {
            "write" -> chunk(p)
            "read" -> if (p.size == 5 && p[0] == 4.toByte()) chunkAcks += p[4].toInt()
            "fetch" -> fetch(p)
            "time" -> time = p
            "fwctl" -> install(p)
            "fwdata" -> { appData.write(p); if (appData.size() >= appAsked) progress() }
        }
    }

    override fun read(at: String): ByteArray? = when (at) {
        "name" -> "Amazfit Active Max".toByteArray()
        "software" -> "3.18.5.1".toByteArray()
        else -> null
    }

    /** Live heart rate, as the standard heart rate characteristic sends it. */
    fun beat(bpm: Int) { sent += "heart" to byteArrayOf(0, bpm.toByte()) }

    private fun chunk(p: ByteArray) {
        require(p[0] == 3.toByte()) { "not a chunk" }
        val flags = p[1].toInt()
        val handle = p[3].toInt() and 255
        if (flags and 1 != 0) {
            incoming = Incoming(handle, le(p, 5, 4).toInt(), le(p, 9, 2).toInt(), flags and 8 != 0)
            incoming!!.data.write(p, 11, p.size - 11)
        } else {
            check(incoming?.handle == handle) { "a chunk of another message" }
            incoming!!.data.write(p, 5, p.size - 5)
        }
        if (flags and 2 == 0) return
        val m = incoming!!
        incoming = null
        var body = m.data.toByteArray()
        if (m.secure) {
            val plain = aes(Cipher.DECRYPT_MODE, key(m.handle), body)
            val seq = le(plain, m.length, 4)
            val sum = le(plain, m.length + 4, 4)
            val crc = CRC32().apply { update(plain, 0, m.length + 4) }.value
            if (seq != sequenceIn || sum != crc) { rejected += "endpoint %04x: number %d (expected %d), sum ok %b".format(m.endpoint, seq, sequenceIn, sum == crc); return }
            sequenceIn = (sequenceIn + 1) and 0xFFFFFFFFL
            body = plain.copyOf(m.length)
        } else if (m.endpoint in encrypted && loggedIn) {
            rejected += "endpoint %04x unencrypted".format(m.endpoint)
            return
        }
        handle(m.endpoint, body)
    }

    private fun handle(endpoint: Int, b: ByteArray) {
        if (endpoint == AUTH) return auth(b)
        if (!loggedIn) return
        when (endpoint) {
            CONNECTION -> if (b[0] == 1.toByte()) send(CONNECTION, byteArrayOf(2) + le16(244))
            BATTERY -> if (b[0] == 3.toByte()) send(BATTERY, byteArrayOf(4, 0, battery.toByte()) + ByteArray(18))
            SERVICES -> if (b[0] == 3.toByte()) {
                val list = listOf(CONNECTION, HEART, NOTIFY, BATTERY, AUTH)
                send(SERVICES, byteArrayOf(4) + le16(list.size) + list.flatMap { le16(it).toList() + (if (it in encrypted) 1 else 0).toByte() }.toByteArray())
            }
            HEART -> if (b[0] == 4.toByte()) { heartModes += b[1].toInt(); send(HEART, byteArrayOf(5, 0)) }
            NOTIFY -> if (b[0] == 1.toByte()) send(NOTIFY, notifyCapabilities) else notifications += b
            APPS -> apps(b)
        }
    }

    private fun auth(b: ByteArray) {
        if (silent) return
        if (b[0] == 4.toByte() && b.size == 52) {
            val theirs = b.copyOfRange(4, 52)
            val shared = ECDH_B163.ecdh_generate_shared(privateKey.clone(), theirs) ?: return send(AUTH, byteArrayOf(0x10, 4, 0x25))
            sequenceIn = le(shared, 0, 4)
            session = ByteArray(16) { (shared[it + 8].toInt() xor authKey[it].toInt()).toByte() }
            send(AUTH, byteArrayOf(0x10, 4, 1) + random + ECDH_B163.ecdh_generate_public(privateKey.clone()))
        } else if (b[0] == 5.toByte() && b.size == 33 && session != null) {
            val ok = b.copyOfRange(1, 17).contentEquals(aes(Cipher.ENCRYPT_MODE, authKey, random)) &&
                b.copyOfRange(17, 33).contentEquals(aes(Cipher.ENCRYPT_MODE, session!!, random))
            if (ok) loggedIn = true else refused++
            send(AUTH, byteArrayOf(0x10, 5, if (ok) 1 else 0x25))
        }
    }

    /** A message in chunks, encrypted when the endpoint is; the last chunk asks for an ack, as Gadgetbridge's does. */
    private fun send(endpoint: Int, data: ByteArray) {
        handleOut = (handleOut + 1) and 255
        val secure = endpoint in encrypted && session != null && loggedIn
        var body = data
        if (secure) {
            var plain = data + le32(7L) // its own running number, which the phone doesn't check
            plain += le32(CRC32().apply { update(plain) }.value)
            plain = plain.copyOf((plain.size + 15) / 16 * 16)
            body = aes(Cipher.ENCRYPT_MODE, key(handleOut), plain)
        }
        var at = 0
        var count = 0
        while (at < body.size) {
            val head = if (count == 0) 11 else 5
            val n = minOf(body.size - at, packet - head)
            val last = at + n >= body.size
            val flags = (if (secure) 8 else 0) or (if (count == 0) 1 else 0) or (if (last) 6 else 0)
            var p = byteArrayOf(3, flags.toByte(), 0, handleOut.toByte(), count.toByte())
            if (count == 0) p += le32(data.size.toLong()) + le16(endpoint)
            sent += "read" to p + body.copyOfRange(at, at + n)
            at += n
            count++
        }
    }

    private fun fetch(p: ByteArray) {
        when (p[0].toInt()) {
            1 -> {
                val kind = p[1].toInt() and 255
                val since = time(p, 2)
                fetches += kind to since
                val block = stored[kind]?.firstOrNull { it.first >= since - 59 }
                fetching = kind to block
                val start = block?.first ?: since
                sent += "fetch" to byteArrayOf(0x10, 1, 1) + le32((block?.second?.size ?: 0).toLong()) + timeBytes(start)
            }
            2 -> {
                val block = fetching?.second ?: return
                block.second.toList().chunked(packet - 1).forEachIndexed { i, part -> sent += "data" to byteArrayOf(i.toByte()) + part.toByteArray() }
                sent += "fetch" to byteArrayOf(0x10, 2, 1) + le32(CRC32().apply { update(block.second) }.value)
            }
            3 -> {
                val (kind, block) = fetching ?: return
                acks += kind to p[1].toInt()
                if (p[1] == 1.toByte() && block != null) stored[kind]?.remove(block)
                fetching = null
                sent += "fetch" to byteArrayOf(0x10, 3, 1)
            }
        }
    }

    // ---- apps ----

    private fun apps(b: ByteArray) {
        if (b[0] == 2.toByte() && b[2] == 1.toByte()) send(APPS, byteArrayOf(2, 0, 1) + ByteArray(13) + apps.joinToString("") { "$it;" }.toByteArray() + byteArrayOf(0))
        if (b[0] != 1.toByte() || b.size < 16 || le(b, 8, 4) != APP_ID.toLong()) return
        when (le(b, 2, 2).toInt()) {
            1 -> if (!appOpen) { appOpen = true; app(4, """{"m":"hello"}""".toByteArray()) }
            4 -> appHeard += String(b, 16, b.size - 16)
        }
    }

    /** A message of KinAttic's app on it, with the header of every Zepp OS mini program. */
    private fun app(type: Int, payload: ByteArray) =
        send(APPS, byteArrayOf(1, 1) + le16(type) + le16(20) + le16(if (type == 1) 0 else 1) + le32(APP_ID.toLong()) + le32(0) + payload)

    /** The person opens KinAttic's app: it says hello once the phone answered. */
    fun openApp() { appOpen = false; app(1, byteArrayOf(APP_ID.toByte())) }
    fun closeApp() { appOpen = false; app(2, byteArrayOf(APP_ID.toByte())) }
    /** The person taps a button of the app. */
    fun tap(id: String) = app(4, """{"m":"act","id":"$id"}""".toByteArray())

    private fun control(vararg b: Int) { sent += "fwctl" to b.map { it.toByte() }.toByteArray() }

    private fun install(p: ByteArray) {
        when (p[0].toInt() and 255) {
            0xD0 -> control(0x10, 0xD0, 1, 0, appChunk and 255, appChunk shr 8)
            0xD2 -> {
                check(p[1] == 8.toByte()) { "not an app" }
                appSize = le(p, 2, 4).toInt(); appCrc = le(p, 6, 4); appData.reset()
                control(0x10, 0xD2, 1)
            }
            0xD3 -> if (installError != 0) control(0x10, 0xD3, installError) else { appAsked = minOf(appChunk, appSize); control(0x10, 0xD3, 1) }
            0xD5 -> control(0x10, 0xD5, 1)
            0xD6 -> {
                val all = appData.toByteArray()
                val ok = all.size == appSize && CRC32().apply { update(all) }.value == appCrc
                if (ok) { installed = all; apps.removeAll { it.startsWith("%x-".format(APP_ID)) }; apps += "%x-1.0.0".format(APP_ID) }
                control(0x10, 0xD6, if (ok) 1 else 0x20)
            }
        }
    }

    private fun progress() {
        val at = appData.size()
        appAsked = minOf(at + appChunk, appSize)
        sent += "fwctl" to byteArrayOf(0x10, 0xD4.toByte()) + le32(at.toLong())
    }

    private fun key(handle: Int) = ByteArray(16) { (session!![it].toInt() xor handle).toByte() }

    companion object {
        const val SERVICES = 0x0000
        const val CONNECTION = 0x0015
        const val HEART = 0x001D
        const val NOTIFY = 0x001E
        const val BATTERY = 0x0029
        const val AUTH = 0x0082
        const val APPS = 0x00A0
        const val APP_ID = 9100001
        const val AUTH_KEY = "0123456789abcdef0123456789abcdef"

        fun aes(mode: Int, key: ByteArray, data: ByteArray): ByteArray =
            Cipher.getInstance("AES/ECB/NoPadding").apply { init(mode, SecretKeySpec(key, "AES")) }.doFinal(data)

        fun le(b: ByteArray, at: Int, n: Int): Long { var v = 0L; for (i in n - 1 downTo 0) v = v * 256 + (b[at + i].toLong() and 255); return v }
        fun le16(v: Int) = byteArrayOf(v.toByte(), (v shr 8).toByte())
        fun le32(v: Long) = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v.toInt()).array()

        /** The watch's own date and time and its offset in quarter hours; tests run in UTC. */
        fun timeBytes(t: Long): ByteArray {
            val d = LocalDateTime.ofEpochSecond(t, 0, ZoneOffset.UTC)
            return le16(d.year) + byteArrayOf(d.monthValue.toByte(), d.dayOfMonth.toByte(), d.hour.toByte(), d.minute.toByte(), d.second.toByte(), 0)
        }

        fun time(b: ByteArray, at: Int): Long =
            LocalDateTime.of(le(b, at, 2).toInt(), b[at + 2].toInt(), b[at + 3].toInt(), b[at + 4].toInt(), b[at + 5].toInt(), b[at + 6].toInt())
                .toEpochSecond(ZoneOffset.UTC) - b[at + 7] * 900L
    }
}

internal fun String.unhex(): ByteArray = filterNot { it.isWhitespace() }.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
