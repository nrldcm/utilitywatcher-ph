package ph.utilitywatcher.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** The session token, AES-256-GCM encrypted with a non-exportable Android Keystore key. */
class SessionStore(context: Context) {
    private val prefs = context.getSharedPreferences("session", Context.MODE_PRIVATE)

    @Volatile private var cached: String? = null

    fun load(): String? = cached ?: runCatching {
        val (iv, data) = (prefs.getString(KEY, null) ?: return null).split(':').map { Base64.decode(it, Base64.NO_WRAP) }
        val c = Cipher.getInstance(ALGORITHM).apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv)) }
        String(c.doFinal(data), Charsets.UTF_8)
    }.onFailure { clear() }.getOrNull().also { cached = it } // unreadable (e.g. key lost): just sign in again

    fun save(token: String) {
        val c = Cipher.getInstance(ALGORITHM).apply { init(Cipher.ENCRYPT_MODE, key()) }
        val data = c.doFinal(token.toByteArray())
        prefs.edit().putString(KEY, listOf(c.iv, data).joinToString(":") { Base64.encodeToString(it, Base64.NO_WRAP) }).apply()
        cached = token
    }

    fun clear() {
        cached = null
        prefs.edit().remove(KEY).apply()
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256).build(),
            )
        }.generateKey()
    }

    private companion object {
        const val KEY = "token"
        const val ALIAS = "session_v1"
        const val ALGORITHM = "AES/GCM/NoPadding"
    }
}
