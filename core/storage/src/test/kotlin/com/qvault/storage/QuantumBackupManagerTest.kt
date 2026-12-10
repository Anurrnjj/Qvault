package com.qvault.storage

import com.qvault.crypto.Argon2Config
import com.qvault.crypto.VaultCryptoManager
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.security.GeneralSecurityException

class QuantumBackupManagerTest {
    private val fastConfig = Argon2Config(memoryKiB = 1024, iterations = 1, parallelism = 1)

    @Test
    fun `blob store encrypts decrypts and securely deletes files`() {
        val tempDir = Files.createTempDirectory("qvault_blobs").toFile()
        try {
            val crypto = VaultCryptoManager()
            val init = crypto.initializeVault("MasterPass123!".toCharArray(), fastConfig)
            init.unlockedKeys.use { keys ->
                val store = EncryptedBlobStore(tempDir)
                val pdfBytes = "%PDF-1.7 fake scanned passport document".repeat(500).toByteArray()
                val written = store.writeEncryptedBytes(keys.documentRootKey, pdfBytes)
                val readBack = store.readDecryptedBytes(keys.documentRootKey, written.blobFileName, written.wrappedDek)
                assertArrayEquals(pdfBytes, readBack)

                store.secureDelete(written.blobFileName)
                assertEquals(0, store.listBlobFiles().size)
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `quantum backup supports device restore, new-device recovery kit restore, and rejects tampering`() {
        val crypto = VaultCryptoManager()
        val init = crypto.initializeVault("VaultMaster!2026".toCharArray(), fastConfig)
        val backupManager = QuantumBackupManager()

        init.unlockedKeys.use { keys ->
            val passwords = listOf(
                BackupPasswordRecord(
                    id = "p1",
                    title = "GitHub",
                    username = "anura@example.com",
                    password = "UltraStrongPassword#99",
                    websiteUrl = "https://github.com",
                    normalizedDomain = "github.com",
                    createdAt = 1000L,
                    updatedAt = 2000L,
                ),
            )
            val docBytes = "Scanned Passport PDF Content".toByteArray()
            val docs = listOf(
                BackupDocumentPayload(
                    record = BackupDocumentRecord(
                        id = "d1",
                        title = "Passport",
                        category = "Passport",
                        mimeType = "application/pdf",
                        pageCount = 2,
                        fileSizeBytes = docBytes.size.toLong(),
                        ocrText = "REPUBLIC PASSPORT NO P1234567",
                        tags = "travel,id",
                        payloadEntryName = "docs/d1.pdf",
                        createdAt = 1000L,
                        updatedAt = 2000L,
                    ),
                    documentBytes = docBytes,
                ),
            )

            val out = ByteArrayOutputStream()
            backupManager.exportBackup(
                output = out,
                backupPassphrase = "BackupPassphrase#42".toCharArray(),
                passwords = passwords,
                documents = docs,
                deviceKemPublicKey = keys.kemKeyPair.publicKey,
                recoveryKemPublicKey = init.header.recoveryKemPublicKey(),
                vaultSignKeyPair = keys.signKeyPair,
                argon2Config = fastConfig,
            )
            val archiveBytes = out.toByteArray()

            // 1. Restore on original device
            val deviceRestored = backupManager.restoreWithDeviceKey(
                input = ByteArrayInputStream(archiveBytes),
                backupPassphrase = "BackupPassphrase#42".toCharArray(),
                deviceKemKeyPair = keys.kemKeyPair,
                expectedSignerPublicKey = keys.signKeyPair.publicKey,
            )
            assertEquals("UltraStrongPassword#99", deviceRestored.manifest.passwords.single().password)
            assertArrayEquals(docBytes, deviceRestored.files["docs/d1.pdf"])

            // 2. Restore on a brand-new phone using ONLY Quantum Recovery Kit + passphrase
            val recoveryRestored = backupManager.restoreWithRecoveryKit(
                input = ByteArrayInputStream(archiveBytes),
                backupPassphrase = "BackupPassphrase#42".toCharArray(),
                formattedRecoveryKey = init.formattedRecoveryKey,
            )
            assertEquals("GitHub", recoveryRestored.manifest.passwords.single().title)
            assertEquals("REPUBLIC PASSPORT NO P1234567", recoveryRestored.manifest.documents.single().ocrText)

            // 3. Flip 1 byte in header -> must consistently reject with GeneralSecurityException
            val tamperedHeader = archiveBytes.copyOf().also { it[it.size / 2] = (it[it.size / 2].toInt() xor 0xFF).toByte() }
            assertThrows(GeneralSecurityException::class.java) {
                backupManager.restoreWithRecoveryKit(
                    input = ByteArrayInputStream(tamperedHeader),
                    backupPassphrase = "BackupPassphrase#42".toCharArray(),
                    formattedRecoveryKey = init.formattedRecoveryKey,
                )
            }

            // 4. Flip 1 byte in encrypted payload -> ML-DSA-87 + Ed25519 verification must fail BEFORE decryption
            val headerLen = java.nio.ByteBuffer.wrap(archiveBytes, 8, 4).int
            val payloadOffset = 8 + 4 + headerLen + 4
            val tamperedPayload = archiveBytes.copyOf().also {
                it[payloadOffset] = (it[payloadOffset].toInt() xor 0x01).toByte()
            }
            val ex = assertThrows(GeneralSecurityException::class.java) {
                backupManager.restoreWithRecoveryKit(
                    input = ByteArrayInputStream(tamperedPayload),
                    backupPassphrase = "BackupPassphrase#42".toCharArray(),
                    formattedRecoveryKey = init.formattedRecoveryKey,
                )
            }
            org.junit.Assert.assertTrue(ex.message.orEmpty().contains("ML-DSA-87"))
        }
    }
}
