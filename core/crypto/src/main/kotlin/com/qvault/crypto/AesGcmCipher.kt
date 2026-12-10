package com.qvault.crypto

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Authenticated AES-256-GCM encryption for discrete secrets and large streaming files (PDFs/images).
 *
 * - Discrete format: `[12-byte random nonce][ciphertext || 16-byte GCM tag]`
 * - Streaming format: `[4-byte magic "QGC1"][12-byte base nonce][4-byte chunk size]`
 *   followed by framed chunks: `[4-byte cipherLen][1-byte isFinal][chunkCiphertext || 16-byte tag]`
 *   where each chunk nonce = `baseNonce XOR chunkIndex` and AAD binds `(contextAad || chunkIndex || isFinal)`
 *   to prevent truncation, reordering, or chunk splicing attacks.
 */
object AesGcmCipher {
    const val KEY_SIZE_BYTES = 32
    const val NONCE_SIZE_BYTES = 12
    const val TAG_SIZE_BITS = 128
    const val DEFAULT_CHUNK_SIZE = 64 * 1024 // 64 KiB

    private val STREAM_MAGIC = byteArrayOf('Q'.code.toByte(), 'G'.code.toByte(), 'C'.code.toByte(), '1'.code.toByte())
    private val secureRandom = SecureRandom()

    fun encrypt(
        key: SecretBytes,
        plaintext: ByteArray,
        aad: ByteArray = ByteArray(0),
    ): ByteArray {
        require(key.size == KEY_SIZE_BYTES) { "AES-256 key must be 32 bytes" }
        val nonce = ByteArray(NONCE_SIZE_BYTES).also { secureRandom.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        key.useBytes { keyBytes ->
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(TAG_SIZE_BITS, nonce))
        }
        if (aad.isNotEmpty()) {
            cipher.updateAAD(aad)
        }
        val ciphertextWithTag = cipher.doFinal(plaintext)
        return ByteArray(NONCE_SIZE_BYTES + ciphertextWithTag.size).apply {
            System.arraycopy(nonce, 0, this, 0, NONCE_SIZE_BYTES)
            System.arraycopy(ciphertextWithTag, 0, this, NONCE_SIZE_BYTES, ciphertextWithTag.size)
        }
    }

    fun decrypt(
        key: SecretBytes,
        nonceAndCiphertext: ByteArray,
        aad: ByteArray = ByteArray(0),
    ): ByteArray {
        require(key.size == KEY_SIZE_BYTES) { "AES-256 key must be 32 bytes" }
        if (nonceAndCiphertext.size < NONCE_SIZE_BYTES + TAG_SIZE_BITS / 8) {
            throw GeneralSecurityException("Ciphertext too short")
        }
        val nonce = nonceAndCiphertext.copyOfRange(0, NONCE_SIZE_BYTES)
        val ciphertext = nonceAndCiphertext.copyOfRange(NONCE_SIZE_BYTES, nonceAndCiphertext.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        key.useBytes { keyBytes ->
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(TAG_SIZE_BITS, nonce))
        }
        if (aad.isNotEmpty()) {
            cipher.updateAAD(aad)
        }
        return cipher.doFinal(ciphertext)
    }

    /**
     * Streams [input] into [output] using chunked AES-256-GCM encryption.
     */
    fun encryptStream(
        key: SecretBytes,
        input: InputStream,
        output: OutputStream,
        contextAad: ByteArray = ByteArray(0),
        chunkSize: Int = DEFAULT_CHUNK_SIZE,
    ): Long {
        require(key.size == KEY_SIZE_BYTES) { "AES-256 key must be 32 bytes" }
        require(chunkSize in 1024..(4 * 1024 * 1024)) { "Invalid chunkSize: $chunkSize" }

        val baseNonce = ByteArray(NONCE_SIZE_BYTES).also { secureRandom.nextBytes(it) }
        val dataOut = DataOutputStream(output)
        dataOut.write(STREAM_MAGIC)
        dataOut.write(baseNonce)
        dataOut.writeInt(chunkSize)

        val buffer = ByteArray(chunkSize)
        val nextBuffer = ByteArray(chunkSize)
        var currentLen = readFullyUpTo(input, buffer)
        var chunkIndex = 0L
        var totalPlaintextBytes = 0L

        val keySpec = key.useBytes { SecretKeySpec(it, "AES") }

        // Always emit at least one final chunk (handles 0-byte files cleanly).
        while (true) {
            val nextLen = if (currentLen > 0) readFullyUpTo(input, nextBuffer) else -1
            val isFinal = nextLen <= 0
            val plainLen = if (currentLen > 0) currentLen else 0
            totalPlaintextBytes += plainLen

            val chunkNonce = deriveChunkNonce(baseNonce, chunkIndex)
            val chunkAad = buildChunkAad(contextAad, chunkIndex, isFinal)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, keySpec, GCMParameterSpec(TAG_SIZE_BITS, chunkNonce))
            cipher.updateAAD(chunkAad)
            val encryptedChunk = cipher.doFinal(buffer, 0, plainLen)

            dataOut.writeInt(encryptedChunk.size)
            dataOut.writeByte(if (isFinal) 1 else 0)
            dataOut.write(encryptedChunk)

            if (isFinal) break
            System.arraycopy(nextBuffer, 0, buffer, 0, nextLen)
            currentLen = nextLen
            chunkIndex++
        }

        SecretBytes.zeroize(buffer, nextBuffer)
        dataOut.flush()
        return totalPlaintextBytes
    }

    /**
     * Decrypts a chunked AES-256-GCM stream produced by [encryptStream].
     * Throws [GeneralSecurityException] if truncated, reordered, modified, or AAD mismatches.
     */
    fun decryptStream(
        key: SecretBytes,
        input: InputStream,
        output: OutputStream,
        contextAad: ByteArray = ByteArray(0),
    ): Long {
        require(key.size == KEY_SIZE_BYTES) { "AES-256 key must be 32 bytes" }
        val dataIn = DataInputStream(input)
        val magic = ByteArray(4)
        try {
            dataIn.readFully(magic)
        } catch (e: EOFException) {
            throw GeneralSecurityException("Truncated encrypted stream header", e)
        }
        if (!magic.contentEquals(STREAM_MAGIC)) {
            throw GeneralSecurityException("Invalid encrypted stream magic header")
        }

        val baseNonce = ByteArray(NONCE_SIZE_BYTES)
        dataIn.readFully(baseNonce)
        val chunkSize = dataIn.readInt()
        if (chunkSize !in 1024..(4 * 1024 * 1024)) {
            throw GeneralSecurityException("Invalid chunk size in header: $chunkSize")
        }

        val keySpec = key.useBytes { SecretKeySpec(it, "AES") }
        var chunkIndex = 0L
        var totalPlaintextBytes = 0L
        var sawFinalChunk = false

        while (!sawFinalChunk) {
            val cipherLen: Int
            val isFinalByte: Byte
            try {
                cipherLen = dataIn.readInt()
                isFinalByte = dataIn.readByte()
            } catch (e: EOFException) {
                throw GeneralSecurityException("Stream truncated before final authenticated chunk", e)
            }

            if (cipherLen < TAG_SIZE_BITS / 8 || cipherLen > chunkSize + TAG_SIZE_BITS / 8) {
                throw GeneralSecurityException("Invalid chunk ciphertext length: $cipherLen")
            }
            val isFinal = when (isFinalByte.toInt()) {
                0 -> false
                1 -> true
                else -> throw GeneralSecurityException("Invalid final chunk flag: $isFinalByte")
            }

            val encryptedChunk = ByteArray(cipherLen)
            try {
                dataIn.readFully(encryptedChunk)
            } catch (e: EOFException) {
                throw GeneralSecurityException("Truncated chunk payload at index $chunkIndex", e)
            }

            val chunkNonce = deriveChunkNonce(baseNonce, chunkIndex)
            val chunkAad = buildChunkAad(contextAad, chunkIndex, isFinal)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, keySpec, GCMParameterSpec(TAG_SIZE_BITS, chunkNonce))
            cipher.updateAAD(chunkAad)
            val decrypted = cipher.doFinal(encryptedChunk)
            try {
                if (decrypted.isNotEmpty()) {
                    output.write(decrypted)
                    totalPlaintextBytes += decrypted.size
                }
            } finally {
                SecretBytes.zeroize(decrypted)
            }

            sawFinalChunk = isFinal
            chunkIndex++
        }

        // Ensure no trailing unauthenticated bytes exist after final chunk
        if (dataIn.read() != -1) {
            throw GeneralSecurityException("Unexpected trailing data after final authenticated chunk")
        }
        output.flush()
        return totalPlaintextBytes
    }

    private fun readFullyUpTo(input: InputStream, target: ByteArray): Int {
        var offset = 0
        while (offset < target.size) {
            val read = input.read(target, offset, target.size - offset)
            if (read == -1) break
            offset += read
        }
        return if (offset == 0) -1 else offset
    }

    private fun deriveChunkNonce(baseNonce: ByteArray, chunkIndex: Long): ByteArray {
        val nonce = baseNonce.copyOf()
        val indexBytes = ByteBuffer.allocate(8).putLong(chunkIndex).array()
        for (i in 0 until 8) {
            nonce[NONCE_SIZE_BYTES - 8 + i] = (nonce[NONCE_SIZE_BYTES - 8 + i].toInt() xor indexBytes[i].toInt()).toByte()
        }
        return nonce
    }

    private fun buildChunkAad(contextAad: ByteArray, chunkIndex: Long, isFinal: Boolean): ByteArray {
        return ByteBuffer.allocate(contextAad.size + 9)
            .put(contextAad)
            .putLong(chunkIndex)
            .put(if (isFinal) 1.toByte() else 0.toByte())
            .array()
    }
}
