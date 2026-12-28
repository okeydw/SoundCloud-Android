package com.scd.android

import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface SessionCipher {
    fun encrypt(plain: String): String
    fun decrypt(encoded: String): String
}

interface SessionKeyValue {
    fun getString(key: String): String?
    fun update(block: (SessionEditor) -> Unit)
}

interface SessionEditor {
    fun putString(key: String, value: String)
    fun remove(key: String)
}

private class SharedPrefsSessionKeyValue(private val sp: SharedPreferences) : SessionKeyValue {
    override fun getString(key: String): String? = sp.getString(key, null)

    override fun update(block: (SessionEditor) -> Unit) {
        val editor = sp.edit()
        block(object : SessionEditor {
            override fun putString(key: String, value: String) {
                editor.putString(key, value)
            }

            override fun remove(key: String) {
                editor.remove(key)
            }
        })
        editor.apply()
    }
}

object AndroidKeystoreSessionCipher : SessionCipher {
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "scd_session_aes_gcm_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128
    private const val PREFIX = "v1:"
    private val lock = Any()

    private fun getOrCreateKey(): SecretKey = synchronized(lock) {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        gen.init(spec)
        gen.generateKey()
    }

    override fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plain.toByteArray(StandardCharsets.UTF_8))
        val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
        val dataB64 = Base64.encodeToString(ciphertext, Base64.NO_WRAP)
        return "$PREFIX$ivB64:$dataB64"
    }

    override fun decrypt(encoded: String): String {
        require(encoded.startsWith(PREFIX)) { "Unsupported session format" }
        val parts = encoded.removePrefix(PREFIX).split(':')
        require(parts.size == 2) { "Malformed encrypted session" }
        val iv = Base64.decode(parts[0], Base64.NO_WRAP)
        val ciphertext = Base64.decode(parts[1], Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        val plain = cipher.doFinal(ciphertext)
        return String(plain, StandardCharsets.UTF_8)
    }
}

object SessionStore {
    const val KEY_LEGACY = "session_id"
    const val KEY_ENCRYPTED = "session_id_enc"

    fun load(
        prefs: SharedPreferences,
        cipher: SessionCipher = AndroidKeystoreSessionCipher,
    ): String? = load(SharedPrefsSessionKeyValue(prefs), cipher)

    fun store(
        prefs: SharedPreferences,
        id: String?,
        cipher: SessionCipher = AndroidKeystoreSessionCipher,
    ) = store(SharedPrefsSessionKeyValue(prefs), id, cipher)

    fun load(
        kv: SessionKeyValue,
        cipher: SessionCipher,
    ): String? {
        val encrypted = kv.getString(KEY_ENCRYPTED)?.takeIf { it.isNotEmpty() }
        val legacy = kv.getString(KEY_LEGACY)?.takeIf { it.isNotEmpty() }
        if (encrypted != null) {
            try {
                val decrypted = cipher.decrypt(encrypted)
                if (legacy != null) {
                    kv.update { it.remove(KEY_LEGACY) }
                }
                return decrypted
            } catch (e: Exception) {
                logFailure("decrypt", e)
                if (legacy != null) {
                    val reEncrypted = runCatching { cipher.encrypt(legacy) }
                        .onFailure { logFailure("re-encrypt", it) }
                        .getOrNull()
                    kv.update { editor ->
                        if (reEncrypted != null) {
                            editor.putString(KEY_ENCRYPTED, reEncrypted)
                            editor.remove(KEY_LEGACY)
                        } else {
                            editor.remove(KEY_ENCRYPTED)
                        }
                    }
                    return legacy
                }
                kv.update { it.remove(KEY_ENCRYPTED) }
                return null
            }
        }
        if (legacy != null) {
            val migrated = runCatching { cipher.encrypt(legacy) }
                .onFailure { logFailure("migrate", it) }
                .getOrNull()
            if (migrated != null) {
                kv.update { editor ->
                    editor.putString(KEY_ENCRYPTED, migrated)
                    editor.remove(KEY_LEGACY)
                }
            }
            return legacy
        }
        return null
    }

    fun store(
        kv: SessionKeyValue,
        id: String?,
        cipher: SessionCipher,
    ) {
        if (id.isNullOrEmpty()) {
            kv.update { editor ->
                editor.remove(KEY_ENCRYPTED)
                editor.remove(KEY_LEGACY)
            }
            return
        }
        val encrypted = runCatching { cipher.encrypt(id) }
            .onFailure { logFailure("encrypt", it) }
            .getOrNull()
        kv.update { editor ->
            if (encrypted != null) {
                editor.putString(KEY_ENCRYPTED, encrypted)
                editor.remove(KEY_LEGACY)
            } else {
                editor.putString(KEY_LEGACY, id)
                editor.remove(KEY_ENCRYPTED)
            }
        }
    }

    private fun logFailure(action: String, error: Throwable) {
        runCatching { Logs.add("session", "keystore $action failed: ${error.javaClass.simpleName}") }
    }
}
