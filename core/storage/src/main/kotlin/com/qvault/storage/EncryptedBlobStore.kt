package com.qvault.storage

import com.qvault.crypto.AesGcmCipher
import com.qvault.crypto.SecretBytes
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.UUID

data class EncryptedBlobResult(
    val blobFileName: String,
    val wrappedDek: ByteArray,
    val plaintextSizeBytes: Long,
)

/**
 * Manages per-document encrypted `.qblob` files on private internal storage.
 *
 * Each stored file receives a fresh random 256-bit Data Encryption Key (DEK),
 * wrapped under `documentRootKey` using AES-256-GCM with `blobId` bound as AAD,
 * and streamed in 64 KiB authenticated chunks.
 */
class EncryptedBlobStore(
    private val blobDir: File,
    private val secureRandom: SecureRandom = SecureRandom(),
) {
    init {
        if (!blobDir.exists()) {
            blobDir.mkdirs()
        }
    }

    fun writeEncryptedStream(
        documentRootKey: SecretBytes,
        input: InputStream,
        blobId: String = UUID.randomUUID().toString(),
    ): EncryptedBlobResult {
        val blobFileName = "$blobId.qblob"
        val targetFile = resolveSafeFile(blobFileName)
        val dek = SecretBytes(ByteArray(32).also { secureRandom.nextBytes(it) })
        val aad = blobId.toByteArray(StandardCharsets.UTF_8)

        return try {
            val wrappedDek = dek.useBytes { dekBytes ->
                AesGcmCipher.encrypt(documentRootKey, dekBytes, aad)
            }
            val plaintextBytes = targetFile.outputStream().buffered().use { out ->
                AesGcmCipher.encryptStream(dek, input, out, contextAad = aad)
            }
            EncryptedBlobResult(
                blobFileName = blobFileName,
                wrappedDek = wrappedDek,
                plaintextSizeBytes = plaintextBytes,
            )
        } catch (e: Exception) {
            secureDelete(blobFileName)
            throw e
        } finally {
            dek.close()
        }
    }

    fun writeEncryptedBytes(
        documentRootKey: SecretBytes,
        plaintext: ByteArray,
        blobId: String = UUID.randomUUID().toString(),
    ): EncryptedBlobResult {
        return writeEncryptedStream(documentRootKey, ByteArrayInputStream(plaintext), blobId)
    }

    fun readDecryptedToStream(
        documentRootKey: SecretBytes,
        blobFileName: String,
        wrappedDek: ByteArray,
        output: OutputStream,
    ): Long {
        val blobId = blobFileName.removeSuffix(".qblob")
        val aad = blobId.toByteArray(StandardCharsets.UTF_8)
        val sourceFile = resolveSafeFile(blobFileName)
        val dek = SecretBytes(AesGcmCipher.decrypt(documentRootKey, wrappedDek, aad))
        return try {
            sourceFile.inputStream().buffered().use { input ->
                AesGcmCipher.decryptStream(dek, input, output, contextAad = aad)
            }
        } finally {
            dek.close()
        }
    }

    fun readDecryptedBytes(
        documentRootKey: SecretBytes,
        blobFileName: String,
        wrappedDek: ByteArray,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        readDecryptedToStream(documentRootKey, blobFileName, wrappedDek, out)
        return out.toByteArray()
    }

    /**
     * Overwrites file bytes with random data before unlinking to minimize plaintext/ciphertext remnants.
     */
    fun secureDelete(blobFileName: String): Boolean {
        val file = resolveSafeFile(blobFileName)
        if (!file.exists()) return false
        return try {
            val length = file.length()
            if (length > 0) {
                RandomAccessFile(file, "rws").use { raf ->
                    val wipeBuf = ByteArray(minOf(length, 64 * 1024L).toInt())
                    var remaining = length
                    while (remaining > 0) {
                        secureRandom.nextBytes(wipeBuf)
                        val chunk = minOf(remaining, wipeBuf.size.toLong()).toInt()
                        raf.write(wipeBuf, 0, chunk)
                        remaining -= chunk
                    }
                    raf.fd.sync()
                }
            }
            file.delete()
        } catch (_: Exception) {
            file.delete()
        }
    }

    fun listBlobFiles(): List<File> =
        blobDir.listFiles { f -> f.isFile && f.name.endsWith(".qblob") }?.toList().orEmpty()

    fun getBlobFile(blobFileName: String): File = resolveSafeFile(blobFileName)

    private fun resolveSafeFile(fileName: String): File {
        require(!fileName.contains("/") && !fileName.contains("\\") && !fileName.contains("..")) {
            "Invalid blob file name: $fileName"
        }
        return File(blobDir, fileName)
    }
}
