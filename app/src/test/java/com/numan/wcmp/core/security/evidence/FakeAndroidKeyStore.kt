package com.numan.wcmp.core.security.evidence

import android.security.keystore.KeyGenParameterSpec
import java.io.InputStream
import java.io.OutputStream
import java.security.Key
import java.security.KeyStore
import java.security.KeyStoreSpi
import java.security.Provider
import java.security.SecureRandom
import java.security.Security
import java.security.UnrecoverableKeyException
import java.security.cert.Certificate
import java.security.spec.AlgorithmParameterSpec
import java.util.Collections
import java.util.Date
import java.util.Enumeration
import javax.crypto.KeyGenerator
import javax.crypto.KeyGeneratorSpi
import javax.crypto.SecretKey

/**
 * Stands in for the phone's key store, so the real key code runs in tests. It answers an error the
 * way Android 12 and later do: asking whether a key exists says no, and asking for the key throws.
 */
object FakeAndroidKeyStore {
    val keys = HashMap<String, SecretKey>()
    var hasError = false

    fun install() {
        keys.clear()
        hasError = false
        Security.removeProvider("AndroidKeyStore")
        Security.addProvider(FakeProvider())
    }

    fun remove() = Security.removeProvider("AndroidKeyStore")
}

private class FakeProvider : Provider("AndroidKeyStore", 1.0, "For tests") {
    init {
        put("KeyStore.AndroidKeyStore", FakeKeyStoreSpi::class.java.name)
        put("KeyGenerator.AES", FakeKeyGeneratorSpi::class.java.name)
    }
}

class FakeKeyStoreSpi : KeyStoreSpi() {
    override fun engineGetKey(alias: String, password: CharArray?): Key? {
        if (FakeAndroidKeyStore.hasError) throw UnrecoverableKeyException("System error")
        return FakeAndroidKeyStore.keys[alias]
    }

    override fun engineGetEntry(alias: String, protection: KeyStore.ProtectionParameter?): KeyStore.Entry? =
        (engineGetKey(alias, null) as SecretKey?)?.let { KeyStore.SecretKeyEntry(it) }

    override fun engineContainsAlias(alias: String) =
        !FakeAndroidKeyStore.hasError && alias in FakeAndroidKeyStore.keys

    override fun engineIsKeyEntry(alias: String) = engineContainsAlias(alias)
    override fun engineIsCertificateEntry(alias: String) = false
    override fun engineAliases(): Enumeration<String> = Collections.enumeration(FakeAndroidKeyStore.keys.keys)
    override fun engineSize() = FakeAndroidKeyStore.keys.size
    override fun engineLoad(stream: InputStream?, password: CharArray?) = Unit
    override fun engineStore(stream: OutputStream?, password: CharArray?) = Unit
    override fun engineGetCertificateChain(alias: String): Array<Certificate>? = null
    override fun engineGetCertificate(alias: String): Certificate? = null
    override fun engineGetCreationDate(alias: String): Date? = null
    override fun engineGetCertificateAlias(cert: Certificate?): String? = null
    override fun engineDeleteEntry(alias: String) { FakeAndroidKeyStore.keys.remove(alias) }
    override fun engineSetKeyEntry(alias: String, key: Key, password: CharArray?, chain: Array<Certificate>?) =
        throw UnsupportedOperationException()
    override fun engineSetKeyEntry(alias: String, key: ByteArray, chain: Array<Certificate>?) =
        throw UnsupportedOperationException()
    override fun engineSetCertificateEntry(alias: String, cert: Certificate?) =
        throw UnsupportedOperationException()
}

/** Like the real one, a new key silently replaces an older one with the same name. */
class FakeKeyGeneratorSpi : KeyGeneratorSpi() {
    private lateinit var alias: String

    override fun engineInit(spec: AlgorithmParameterSpec, random: SecureRandom?) {
        alias = (spec as KeyGenParameterSpec).keystoreAlias
    }

    override fun engineInit(random: SecureRandom?) = Unit
    override fun engineInit(size: Int, random: SecureRandom?) = Unit

    override fun engineGenerateKey(): SecretKey =
        KeyGenerator.getInstance("AES", "SunJCE").apply { init(256) }.generateKey()
            .also { FakeAndroidKeyStore.keys[alias] = it }
}
