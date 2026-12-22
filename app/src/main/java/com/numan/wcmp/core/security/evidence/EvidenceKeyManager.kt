package com.numan.wcmp.core.security.evidence

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/** A key, and the number each photo carries to say that it was encrypted with this one. */
class PhotoKey(val number: Int, val key: SecretKey)

/**
 * The keys that photos are encrypted with. They are kept by the phone and can't be copied out of it,
 * so a key that is replaced takes every photo made with it along. That is why keys are numbered, and
 * a number that a saved photo needs is never given to a new key.
 */
interface EvidenceKeyManager {
    /**
     * The key for a new photo. Makes one if the phone has none.
     *
     * @param newestUsed the highest key number among the saved photos, or 0 when there are none.
     * @throws KeyUnavailableException when the phone can't say whether it has the key.
     */
    fun keyForNewPhoto(newestUsed: Int): PhotoKey

    /**
     * The key a saved photo was encrypted with. Never makes one.
     *
     * @throws KeyUnavailableException when the phone doesn't have it, or can't give it right now.
     */
    fun keyFor(number: Int): SecretKey
}

class DefaultEvidenceKeyManager : EvidenceKeyManager {

    @Synchronized
    override fun keyForNewPhoto(newestUsed: Int): PhotoKey {
        val current = maxOf(newestUsed, 1)
        find(current)?.let { return PhotoKey(current, it) }

        // The phone says the key is gone. Before Android 12 it can also say that when it has a problem,
        // so the name stays free for the key to come back to.
        val next = if (newestUsed == 0) 1 else newestUsed + 1
        if (next > LAST_NUMBER) throw KeyUnavailableException("All key numbers are used")
        create(next)
        return PhotoKey(next, find(next) ?: throw KeyUnavailableException("The new key $next can't be found"))
    }

    @Synchronized
    override fun keyFor(number: Int): SecretKey =
        find(number) ?: throw KeyUnavailableException("The phone has no key $number")

    /**
     * Null when the phone has no such key. Asks for the key itself, because containsAlias also answers
     * no when the key store has a problem.
     */
    private fun find(number: Int): SecretKey? = try {
        val keyStore = KeyStore.getInstance(KEY_STORE).apply { load(null) }
        keyStore.getKey(alias(number), null) as SecretKey?
    } catch (e: Exception) {
        throw KeyUnavailableException("The key store had a problem with key $number", e)
    }

    private fun create(number: Int) {
        try {
            KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEY_STORE).apply {
                init(
                    KeyGenParameterSpec.Builder(
                        alias(number),
                        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                    )
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(256)
                        .build()
                )
            }.generateKey()
        } catch (e: Exception) {
            throw KeyUnavailableException("Key $number could not be made", e)
        }
    }

    private companion object {
        const val KEY_STORE = "AndroidKeyStore"

        /** The number has to fit in one byte. */
        const val LAST_NUMBER = 255

        fun alias(number: Int) = "WCMP_Evidence_Key_V$number"
    }
}
