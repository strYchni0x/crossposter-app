package org.willnat.crossposter.core.storage

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Geheimnisse mit AES-GCM verschluesselt; der Schluessel liegt im Android Keystore
 * und verlaesst ihn nie. Der Geheimtext steht in privaten SharedPreferences.
 */
class AndroidCredentialStore(context: Context) : CredentialStore {
    private val prefs = context.applicationContext.getSharedPreferences("crossposter_secrets", Context.MODE_PRIVATE)

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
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

    override fun read(key: String): String? {
        val stored = prefs.getString(key, null) ?: return null
        val raw = Base64.decode(stored, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, raw, 0, IV_SIZE))
        return cipher.doFinal(raw, IV_SIZE, raw.size - IV_SIZE).decodeToString()
    }

    override fun write(key: String, secret: String) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val iv = cipher.iv
        check(iv.size == IV_SIZE)
        val data = iv + cipher.doFinal(secret.encodeToByteArray())
        prefs.edit().putString(key, Base64.encodeToString(data, Base64.NO_WRAP)).apply()
    }

    override fun delete(key: String) {
        prefs.edit().remove(key).apply()
    }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "crossposter_secrets"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_SIZE = 12
    }
}

object AndroidPlatform {
    fun accountManager(context: Context) = AccountManager(
        FileAccountRepository(context.filesDir.toPath().resolve("accounts.json")),
        AndroidCredentialStore(context),
        FileGroupRepository(context.filesDir.toPath().resolve("groups.json")),
    )

    fun postArchive(context: Context): PostArchive = FilePostArchive(context.filesDir.toPath().resolve("archive"))

    fun settings(context: Context): SettingsRepository = FileSettingsRepository(context.filesDir.toPath().resolve("settings.json"))
}
