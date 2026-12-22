package com.numan.wcmp.core.security.evidence

import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/** A key manager that always has the same key, for tests about something else. */
class OneKey : EvidenceKeyManager {
    private val key: SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    override fun keyForNewPhoto(newestUsed: Int) = PhotoKey(1, key)
    override fun keyFor(number: Int) = key
}
