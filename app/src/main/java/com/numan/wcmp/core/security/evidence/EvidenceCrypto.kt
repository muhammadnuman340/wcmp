package com.numan.wcmp.core.security.evidence

import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.InputStream
import java.io.RandomAccessFile
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.spec.GCMParameterSpec

object EvidenceCrypto {

    private const val ALGORITHM = "AES/GCM/NoPadding"
    private const val TAG_LENGTH_BIT = 128
    private const val IV_LENGTH_BYTE = 12
    private const val MAX_IN_MEMORY_BYTES = 40L * 1024 * 1024
    const val MIN_ENCRYPTED_FILE_SIZE_BYTES = 1 + 1 + IV_LENGTH_BYTE + (TAG_LENGTH_BIT / 8) // 30 bytes
    const val FILE_EXTENSION = "enc"

    /**
     * Encrypts [plaintextFile] into [encryptedFile], which must be in the folder with the other photos.
     *
     * @return the number of the key it was encrypted with.
     */
    fun encryptFile(
        keyManager: EvidenceKeyManager,
        plaintextFile: File,
        encryptedFile: File
    ): Int {
        val photoKey = keyManager.keyForNewPhoto(newestKeyNumber(encryptedFile.parentFile))

        val cipher = Cipher.getInstance(ALGORITHM)
        try {
            cipher.init(Cipher.ENCRYPT_MODE, photoKey.key)
        } catch (e: java.security.InvalidAlgorithmParameterException) {
            val fallbackIv = ByteArray(IV_LENGTH_BYTE)
            SecureRandom().nextBytes(fallbackIv)
            cipher.init(Cipher.ENCRYPT_MODE, photoKey.key, GCMParameterSpec(TAG_LENGTH_BIT, fallbackIv))
        }
        val iv = cipher.iv ?: throw EvidenceEncryptionException("Cipher IV was not generated")

        FileOutputStream(encryptedFile).use { out ->
            out.write(EvidenceEncryptionVersion.V2)
            out.write(photoKey.number)
            out.write(iv.size)
            out.write(iv)

            FileInputStream(plaintextFile).use { input ->
                val buffer = ByteArray(8192)
                var bytesRead: Int
                while (input.read(buffer).also { bytesRead = it } != -1) {
                    val output = cipher.update(buffer, 0, bytesRead)
                    if (output != null) out.write(output)
                }
            }
            val finalOutput = cipher.doFinal()
            if (finalOutput != null) out.write(finalOutput)
            out.fd.sync()
        }

        secureDelete(plaintextFile)
        return photoKey.number
    }

    /** The highest key number that a photo in [folder] needs, or 0 when there are no photos. */
    fun newestKeyNumber(folder: File?): Int {
        if (folder == null || !folder.exists()) return 0
        // Not being able to look is different from there being nothing
        val photos = folder.listFiles { file -> file.extension == FILE_EXTENSION }
            ?: throw EvidenceEncryptionException("The saved photos can't be listed")
        return photos.maxOfOrNull(::keyNumber) ?: 0
    }

    private fun keyNumber(photo: File): Int = try {
        FileInputStream(photo).use {
            when (it.read()) {
                EvidenceEncryptionVersion.V1 -> 1
                EvidenceEncryptionVersion.V2 -> it.read().coerceAtLeast(0)
                // Cut off or not a photo, so no key opens it
                else -> 0
            }
        }
    } catch (e: FileNotFoundException) {
        // Deleted a moment ago
        if (photo.exists()) throw e else 0
    }

    fun decryptFile(
        keyManager: EvidenceKeyManager,
        encryptedFile: File,
        decryptedFile: File
    ) {
        FileInputStream(encryptedFile).use { input ->
            val cipher = openCipher(keyManager, input)
            FileOutputStream(decryptedFile).use { out ->
                val buffer = ByteArray(8192)
                var bytesRead: Int
                while (input.read(buffer).also { bytesRead = it } != -1) {
                    val output = cipher.update(buffer, 0, bytesRead)
                    if (output != null) out.write(output)
                }
                try {
                    out.write(finish(cipher))
                } catch (e: EvidenceEncryptionException) {
                    secureDelete(decryptedFile)
                    throw e
                }
            }
        }
    }

    /**
     * Decrypts into memory, so a readable copy of the photo is never written to storage.
     * Nothing is returned unless the whole file passes its integrity check.
     */
    fun decryptToBytes(keyManager: EvidenceKeyManager, encryptedFile: File): ByteArray {
        if (encryptedFile.length() !in MIN_ENCRYPTED_FILE_SIZE_BYTES..MAX_IN_MEMORY_BYTES) {
            throw EvidenceEncryptionException("Unexpected encrypted file size: ${encryptedFile.length()}")
        }
        FileInputStream(encryptedFile).use { input ->
            val cipher = openCipher(keyManager, input)
            return finish(cipher, input.readBytes())
        }
    }

    fun validateIntegrity(
        keyManager: EvidenceKeyManager,
        encryptedFile: File
    ) {
        if (encryptedFile.length() < MIN_ENCRYPTED_FILE_SIZE_BYTES) {
            throw EvidenceEncryptionException("Encrypted file is truncated (< $MIN_ENCRYPTED_FILE_SIZE_BYTES bytes)")
        }
        FileInputStream(encryptedFile).use { input ->
            val cipher = openCipher(keyManager, input)
            val buffer = ByteArray(8192)
            var bytesRead: Int
            while (input.read(buffer).also { bytesRead = it } != -1) {
                cipher.update(buffer, 0, bytesRead)
            }
            finish(cipher)
        }
    }

    fun openDecryptedInputStream(keyManager: EvidenceKeyManager, encryptedFile: File): InputStream {
        val rawStream = BufferedInputStream(FileInputStream(encryptedFile), 8 * 1024)
        try {
            return CipherInputStream(rawStream, openCipher(keyManager, rawStream))
        } catch (e: Exception) {
            runCatching { rawStream.close() }
            throw e
        }
    }

    /** Reads the start of an encrypted file and gets its key ready. [input] is then at the photo itself. */
    private fun openCipher(keyManager: EvidenceKeyManager, input: InputStream): Cipher {
        val keyNumber = when (val version = input.read()) {
            EvidenceEncryptionVersion.V1 -> 1
            EvidenceEncryptionVersion.V2 -> input.read()
            else -> throw EvidenceEncryptionException("Unsupported encryption version: $version")
        }
        val ivLength = input.read()
        if (ivLength != IV_LENGTH_BYTE) {
            throw EvidenceEncryptionException("Invalid IV length: $ivLength")
        }
        val iv = readExactBytes(input, ivLength)
        val key = keyManager.keyFor(keyNumber)
        return try {
            Cipher.getInstance(ALGORITHM).apply {
                init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_LENGTH_BIT, iv))
            }
        } catch (e: Exception) {
            throw KeyUnavailableException("Key $keyNumber could not be used", e)
        }
    }

    /** Tells a photo that was changed from a key store that stopped answering. */
    private fun finish(cipher: Cipher, bytes: ByteArray = ByteArray(0)): ByteArray = try {
        cipher.doFinal(bytes) ?: ByteArray(0)
    } catch (e: AEADBadTagException) {
        throw EvidenceEncryptionException("Integrity check failed or incorrect key", e)
    } catch (e: Exception) {
        throw KeyUnavailableException("The key stopped working before the photo was open", e)
    }

    fun secureDelete(file: File): Boolean {
        if (!file.exists()) return true
        runCatching {
            val length = file.length()
            if (length in 1..(10 * 1024 * 1024)) {
                RandomAccessFile(file, "rws").use { raf ->
                    val zeros = ByteArray(8192)
                    var remaining = length
                    while (remaining > 0) {
                        val toWrite = minOf(remaining, zeros.size.toLong()).toInt()
                        raf.write(zeros, 0, toWrite)
                        remaining -= toWrite
                    }
                }
            }
        }
        return file.delete()
    }

    private fun readExactBytes(input: InputStream, length: Int): ByteArray {
        val buffer = ByteArray(length)
        var totalRead = 0
        while (totalRead < length) {
            val read = input.read(buffer, totalRead, length - totalRead)
            if (read == -1) {
                throw EvidenceEncryptionException("Failed to read IV: expected $length bytes, got $totalRead")
            }
            totalRead += read
        }
        return buffer
    }
}
