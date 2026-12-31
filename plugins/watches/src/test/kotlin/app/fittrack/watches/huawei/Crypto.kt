// SPDX-License-Identifier: AGPL-3.0-or-later
// Ported to Kotlin from Gadgetbridge (Copyright (C) 2022-2026 Damien Gaignon, Martin.JM, Me7c7 and others). See plugins/watches/NOTICE.md.
package app.fittrack.watches.huawei

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * The band's cryptography. The constants are the same in every band of a generation: they prove that
 * the other side speaks the protocol. What protects the data is the random key made when pairing.
 */
object Crypto {
    private val random = SecureRandom()
    fun random(bytes: Int) = ByteArray(bytes).also(random::nextBytes)

    fun sha256(data: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(data)
    fun hmac(key: ByteArray, data: ByteArray): ByteArray = Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(key, "HmacSHA256")); doFinal(data) }

    private fun cipher(mode: Int, gcm: Boolean, key: ByteArray, iv: ByteArray): Cipher =
        Cipher.getInstance(if (gcm) "AES/GCM/NoPadding" else "AES/CBC/PKCS5Padding").apply {
            init(mode, SecretKeySpec(key, "AES"), if (gcm) GCMParameterSpec(128, iv) else IvParameterSpec(iv))
        }

    fun encrypt(data: ByteArray, key: ByteArray, iv: ByteArray, gcm: Boolean = false): ByteArray = cipher(Cipher.ENCRYPT_MODE, gcm, key, iv).doFinal(data)
    fun decrypt(data: ByteArray, key: ByteArray, iv: ByteArray, gcm: Boolean = false): ByteArray = cipher(Cipher.DECRYPT_MODE, gcm, key, iv).doFinal(data)

    private val DIGEST_V1 = "70FB6C24035FDB552F38898AEEDE3F69".unhex()
    private val DIGEST_V2 = "93ACDEF76ACB09857DBFE5261AABCD78".unhex()
    private val DIGEST_V3 = "9C2763A9CCE134766DE3FF6118200553".unhex()

    fun digestSecret(authVersion: Int): ByteArray = when (authVersion) { 1, 4 -> DIGEST_V1; 2 -> DIGEST_V2; else -> DIGEST_V3 }

    /** The two messages both sides sign to show they know the secret. */
    enum class Proof(val message: ByteArray) { CHALLENGE(byteArrayOf(1, 0)), CHALLENGE_V4(byteArrayOf(4, 0)), RESPONSE(byteArrayOf(1, 0x10)) }

    /** The first login, which every band since the Band 2 Pro has: 32 bytes that sign both nonces. */
    fun proof(p: Proof, authVersion: Int, nonces: ByteArray): ByteArray = hmac(hmac(digestSecret(authVersion) + p.message, nonces), nonces)

    /** The "HiChain Lite" login of newer bands, with the band's own [key] mixed in. */
    fun liteProof(p: Proof, authVersion: Int, authAlgo: Int, key: ByteArray, nonces: ByteArray): ByteArray {
        if (authVersion == 2) return hmac(key + p.message, nonces)
        val hash = sha256(key.hex().uppercase().toByteArray())
        val secret = digestSecret(authVersion).let { d -> ByteArray(d.size) { (d[it].toInt() xor hash[it].toInt()).toByte() } } + p.message
        val step = if (authAlgo == 1) {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(PBEKeySpec(secret.hex().uppercase().toCharArray(), nonces.hex().uppercase().toByteArray(), 1000, 256)).encoded
        } else hmac(secret, nonces)
        return hmac(step, nonces)
    }

    private val MIX_V1 = "oujymwq4clv9378y".toByteArray() to "b10jgfd9y7vsuda9".toByteArray()
    private val MIX_V23 = "555386FC632007AA86493522B86AE25C".unhex() to "33079BC57A886D3CF56137096F228000".unhex()

    /** The key that wraps our own one while pairing, made from the band's Bluetooth address. */
    fun wrappingKey(authVersion: Int, bandAddress: String): ByteArray {
        val (a, b) = if (authVersion == 1) MIX_V1 else MIX_V23
        val address = (bandAddress.replace(":", "") + "0000").toByteArray()
        val mixed = sha256(ByteArray(16) { ((a[it].toInt() and 0xFF shl 4) xor (b[it].toInt() and 0xFF)).toByte() })
        return sha256(ByteArray(16) { ((mixed[it].toInt() and 0xFF shr 6) xor (address[it].toInt() and 0xFF)).toByte() }).copyOf(16)
    }

    /** Numbers used once per message: 12 random bytes and a counter the band also checks. */
    class Counter(start: Long = 0) {
        private var value = start
        @Synchronized fun next(): ByteArray {
            value = if (value >= 0xFFFFFFFFL) 1 else value + 1
            return random(12) + ByteArray(4) { (value shr (24 - 8 * it)).toByte() }
        }
    }
}
