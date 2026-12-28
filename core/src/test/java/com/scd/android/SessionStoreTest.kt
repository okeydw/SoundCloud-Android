package com.scd.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.GeneralSecurityException

class SessionStoreTest {
    private class MemoryKv(initial: Map<String, String> = emptyMap()) : SessionKeyValue {
        val data = HashMap(initial)

        override fun getString(key: String): String? = data[key]

        override fun update(block: (SessionEditor) -> Unit) {
            block(object : SessionEditor {
                override fun putString(key: String, value: String) {
                    data[key] = value
                }

                override fun remove(key: String) {
                    data.remove(key)
                }
            })
        }
    }

    private class FakeCipher(
        var failEncrypt: Boolean = false,
        var failDecrypt: Boolean = false,
    ) : SessionCipher {
        override fun encrypt(plain: String): String {
            if (failEncrypt) throw GeneralSecurityException("encrypt error")
            return "enc:" + plain.reversed()
        }

        override fun decrypt(encoded: String): String {
            if (failDecrypt) throw GeneralSecurityException("decrypt error")
            require(encoded.startsWith("enc:"))
            return encoded.removePrefix("enc:").reversed()
        }
    }

    @Test
    fun roundTripStoresEncryptedAndClearsLegacy() {
        val kv = MemoryKv(mapOf(SessionStore.KEY_LEGACY to "old"))
        val cipher = FakeCipher()

        SessionStore.store(kv, "tok-123", cipher)

        assertNull(kv.data[SessionStore.KEY_LEGACY])
        assertTrue(kv.data[SessionStore.KEY_ENCRYPTED]?.startsWith("enc:") == true)
        assertEquals("tok-123", SessionStore.load(kv, cipher))
    }

    @Test
    fun migratesLegacyPlaintextOnFirstLoad() {
        val kv = MemoryKv(mapOf(SessionStore.KEY_LEGACY to "legacy-token"))
        val cipher = FakeCipher()

        val loaded = SessionStore.load(kv, cipher)

        assertEquals("legacy-token", loaded)
        assertNull(kv.data[SessionStore.KEY_LEGACY])
        assertEquals("enc:" + "legacy-token".reversed(), kv.data[SessionStore.KEY_ENCRYPTED])
    }

    @Test
    fun logoutRemovesBothKeys() {
        val kv = MemoryKv(
            mapOf(
                SessionStore.KEY_LEGACY to "old",
                SessionStore.KEY_ENCRYPTED to "enc:dlo",
            ),
        )
        SessionStore.store(kv, null, FakeCipher())

        assertTrue(kv.data.isEmpty())
    }

    @Test
    fun corruptCiphertextClearsEncryptedKeyAndReturnsNull() {
        val kv = MemoryKv(mapOf(SessionStore.KEY_ENCRYPTED to "enc:broken"))
        val loaded = SessionStore.load(kv, FakeCipher(failDecrypt = true))

        assertNull(loaded)
        assertNull(kv.data[SessionStore.KEY_ENCRYPTED])
    }

    @Test
    fun encryptFailureFallsBackToLegacyWithoutLosingSession() {
        val kv = MemoryKv()
        val broken = FakeCipher(failEncrypt = true)

        SessionStore.store(kv, "fallback-tok", broken)
        assertEquals("fallback-tok", kv.data[SessionStore.KEY_LEGACY])
        assertNull(kv.data[SessionStore.KEY_ENCRYPTED])
        assertEquals("fallback-tok", SessionStore.load(kv, broken))
    }

    @Test
    fun failedMigrationKeepsLegacyAndReturnsIt() {
        val kv = MemoryKv(mapOf(SessionStore.KEY_LEGACY to "stay-tok"))
        val loaded = SessionStore.load(kv, FakeCipher(failEncrypt = true))

        assertEquals("stay-tok", loaded)
        assertEquals("stay-tok", kv.data[SessionStore.KEY_LEGACY])
        assertNull(kv.data[SessionStore.KEY_ENCRYPTED])
    }

    @Test
    fun failedDecryptWithLegacyPresentRecoversAndReEncrypts() {
        val kv = MemoryKv(
            mapOf(
                SessionStore.KEY_ENCRYPTED to "bad-format",
                SessionStore.KEY_LEGACY to "good-legacy",
            ),
        )
        val loaded = SessionStore.load(kv, FakeCipher())

        assertEquals("good-legacy", loaded)
        assertNull(kv.data[SessionStore.KEY_LEGACY])
        assertEquals("enc:" + "good-legacy".reversed(), kv.data[SessionStore.KEY_ENCRYPTED])
    }
}
