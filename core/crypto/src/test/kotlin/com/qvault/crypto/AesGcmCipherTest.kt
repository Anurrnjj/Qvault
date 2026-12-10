package com.qvault.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.GeneralSecurityException
import java.security.SecureRandom

class AesGcmCipherTest {
    private fun randomKey(): SecretBytes = SecretBytes(ByteArray(32).also { SecureRandom().nextBytes(it) })

    @Test
    fun `discrete encrypt decrypt and AAD enforcement`() {
        randomKey().use { key ->
            val plain = "super-secret-password".toByteArray()
            val aad = "entry-1:password".toByteArray()
            val ct = AesGcmCipher.encrypt(key, plain, aad)
            assertArrayEquals(plain, AesGcmCipher.decrypt(key, ct, aad))

            assertThrows(GeneralSecurityException::class.java) {
                AesGcmCipher.decrypt(key, ct, "entry-2:password".toByteArray())
            }
        }
    }

    @Test
    fun `chunked stream encryption handles multi-chunk payloads and detects truncation`() {
        randomKey().use { key ->
            val payload = ByteArray(150_000) { (it % 251).toByte() }
            val aad = "doc-uuid-42".toByteArray()

            val encryptedOut = ByteArrayOutputStream()
            val written = AesGcmCipher.encryptStream(key, ByteArrayInputStream(payload), encryptedOut, aad, chunkSize = 4096)
            assertEquals(payload.size.toLong(), written)

            val encryptedBytes = encryptedOut.toByteArray()
            val decryptedOut = ByteArrayOutputStream()
            val read = AesGcmCipher.decryptStream(key, ByteArrayInputStream(encryptedBytes), decryptedOut, aad)
            assertEquals(payload.size.toLong(), read)
            assertArrayEquals(payload, decryptedOut.toByteArray())

            // Truncating final chunk must throw GeneralSecurityException
            val truncated = encryptedBytes.copyOf(encryptedBytes.size - 100)
            assertThrows(GeneralSecurityException::class.java) {
                AesGcmCipher.decryptStream(key, ByteArrayInputStream(truncated), ByteArrayOutputStream(), aad)
            }
        }
    }
}
