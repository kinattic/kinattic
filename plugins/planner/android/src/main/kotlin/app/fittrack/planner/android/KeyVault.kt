package app.fittrack.planner.android

import app.fittrack.shared.android.PluginFiles
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import app.fittrack.planner.ProviderId
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Provider API keys, encrypted with an AES key that never leaves the Android Keystore.
 * Only ciphertext is written to app storage; a backup restored on another phone cannot decrypt it.
 */
class KeyVault(files: PluginFiles) {
    private val prefs = files.secrets(PREFS)

    fun get(provider: ProviderId): String? {
        val stored = prefs.getString(provider.name, null) ?: return null
        return runCatching {
            val bytes = Base64.decode(stored, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORM)
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, bytes, 0, IV_BYTES))
            String(cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES), Charsets.UTF_8)
        }.getOrNull() // A key we cannot decrypt (e.g. restored on another phone) counts as missing.
    }

    fun put(provider: ProviderId, secret: String?) {
        val value = secret?.trim()?.takeIf { it.isNotEmpty() }
        if (value == null) {
            prefs.edit().remove(provider.name).apply()
            return
        }
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val out = cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        prefs.edit().putString(provider.name, Base64.encodeToString(out, Base64.NO_WRAP)).apply()
    }

    fun has(provider: ProviderId): Boolean = get(provider) != null

    private fun secretKey(): SecretKey {
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    companion object {
        const val PREFS = "planner.secrets"
        private const val KEYSTORE = "AndroidKeyStore"
        private const val ALIAS = "fittrack.planner.keys"
        private const val TRANSFORM = "AES/GCM/NoPadding"
        private const val IV_BYTES = 12
    }
}
