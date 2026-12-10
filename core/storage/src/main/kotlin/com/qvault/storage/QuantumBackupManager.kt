package com.qvault.storage

import com.qvault.crypto.AesGcmCipher
import com.qvault.crypto.Argon2Config
import com.qvault.crypto.BouncyCastleArgon2Engine
import com.qvault.crypto.HkdfSha3
import com.qvault.crypto.HybridKemCiphertext
import com.qvault.crypto.HybridKemEngine
import com.qvault.crypto.HybridKemKeyPair
import com.qvault.crypto.HybridKemPublicKey
import com.qvault.crypto.HybridSignKeyPair
import com.qvault.crypto.HybridSignPublicKey
import com.qvault.crypto.HybridSignature
import com.qvault.crypto.HybridSignatureEngine
import com.qvault.crypto.KeyDerivationEngine
import com.qvault.crypto.RecoveryKitCodec
import com.qvault.crypto.SecretBytes
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@Serializable
data class BackupKemSlot(
    val mlKemCiphertextB64: String,
    val x25519EphemeralPubB64: String,
    val wrappedBekB64: String,
)

@Serializable
data class QuantumBackupHeader(
    val formatVersion: Int = 1,
    val createdAtEpochMs: Long,
    val argon2Config: Argon2Config,
    val argon2SaltB64: String,
    val deviceSlot: BackupKemSlot,
    val recoverySlot: BackupKemSlot,
    val signerMlDsaPubB64: String,
    val signerEd25519PubB64: String,
    val passwordCount: Int,
    val documentCount: Int,
)

@Serializable
data class BackupPasswordRecord(
    val id: String,
    val title: String,
    val username: String,
    val password: String,
    val websiteUrl: String? = null,
    val normalizedDomain: String? = null,
    val androidPackageName: String? = null,
    val notes: String? = null,
    val totpSecret: String? = null,
    val category: String = "General",
    val isFavorite: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)

@Serializable
data class BackupDocumentRecord(
    val id: String,
    val title: String,
    val category: String,
    val mimeType: String,
    val pageCount: Int,
    val fileSizeBytes: Long,
    val ocrText: String,
    val tags: String,
    val payloadEntryName: String,
    val thumbnailEntryName: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
)

@Serializable
data class BackupVaultManifest(
    val schemaVersion: Int = 1,
    val exportedAtEpochMs: Long,
    val passwords: List<BackupPasswordRecord>,
    val documents: List<BackupDocumentRecord>,
)

data class BackupDocumentPayload(
    val record: BackupDocumentRecord,
    val documentBytes: ByteArray,
    val thumbnailBytes: ByteArray? = null,
)

data class RestoredBackupBundle(
    val header: QuantumBackupHeader,
    val manifest: BackupVaultManifest,
    val files: Map<String, ByteArray>,
)

/**
 * Exports and restores portable `.qvault` archives protected with full Hybrid Post-Quantum Cryptography:
 * - **Encryption**: Random 256-bit Backup Encryption Key (`BEK`) -> chunked AES-256-GCM payload.
 * - **Dual Hybrid KEM Key Wrapping**: `BEK` is sealed into two independent slots:
 *   1. `deviceSlot`: `Argon2id(passphrase) + ML-KEM-1024 + X25519` (vault device keypair)
 *   2. `recoverySlot`: `Argon2id(passphrase) + ML-KEM-1024 + X25519` (Quantum Recovery Kit deterministic keypair)
 * - **Integrity & Authenticity**: Entire `Header || EncryptedPayload` is signed with **ML-DSA-87 + Ed25519**
 *   and verified strictly *before* decryption begins.
 */
class QuantumBackupManager(
    private val kdfEngine: KeyDerivationEngine = BouncyCastleArgon2Engine(),
    private val kemEngine: HybridKemEngine = HybridKemEngine(),
    private val signEngine: HybridSignatureEngine = HybridSignatureEngine(),
    private val secureRandom: SecureRandom = SecureRandom(),
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun exportBackup(
        output: OutputStream,
        backupPassphrase: CharArray,
        passwords: List<BackupPasswordRecord>,
        documents: List<BackupDocumentPayload>,
        deviceKemPublicKey: HybridKemPublicKey,
        recoveryKemPublicKey: HybridKemPublicKey,
        vaultSignKeyPair: HybridSignKeyPair,
        argon2Config: Argon2Config = Argon2Config(),
    ): QuantumBackupHeader {
        val now = System.currentTimeMillis()
        val salt = ByteArray(32).also { secureRandom.nextBytes(it) }
        val passphraseKey = kdfEngine.deriveKey(backupPassphrase, salt, argon2Config)
        val bek = SecretBytes(ByteArray(32).also { secureRandom.nextBytes(it) })

        try {
            val deviceSlot = wrapBekForRecipient(bek, passphraseKey, deviceKemPublicKey, salt, "device")
            val recoverySlot = wrapBekForRecipient(bek, passphraseKey, recoveryKemPublicKey, salt, "recovery")

            val header = QuantumBackupHeader(
                createdAtEpochMs = now,
                argon2Config = argon2Config,
                argon2SaltB64 = b64Enc(salt),
                deviceSlot = deviceSlot,
                recoverySlot = recoverySlot,
                signerMlDsaPubB64 = b64Enc(vaultSignKeyPair.publicKey.mlDsaPublicKey),
                signerEd25519PubB64 = b64Enc(vaultSignKeyPair.publicKey.ed25519PublicKey),
                passwordCount = passwords.size,
                documentCount = documents.size,
            )
            val headerBytes = json.encodeToString(header).toByteArray(StandardCharsets.UTF_8)

            // Build ZIP payload in memory / stream then chunk-encrypt with BEK
            val manifest = BackupVaultManifest(
                exportedAtEpochMs = now,
                passwords = passwords,
                documents = documents.map { it.record },
            )
            val rawZip = buildPlaintextZip(manifest, documents)
            val encryptedPayloadOut = ByteArrayOutputStream()
            try {
                AesGcmCipher.encryptStream(
                    key = bek,
                    input = ByteArrayInputStream(rawZip),
                    output = encryptedPayloadOut,
                    contextAad = headerBytes,
                )
            } finally {
                SecretBytes.zeroize(rawZip)
            }
            val encryptedPayload = encryptedPayloadOut.toByteArray()

            // Sign (MAGIC || headerBytes || encryptedPayload) with ML-DSA-87 + Ed25519
            val digestToSign = HkdfSha3.sha3_512(MAGIC, headerBytes, encryptedPayload)
            val signature = signEngine.sign(digestToSign, vaultSignKeyPair.privateKey, BACKUP_SIGN_DOMAIN)

            val dataOut = DataOutputStream(output)
            dataOut.write(MAGIC)
            dataOut.writeInt(headerBytes.size)
            dataOut.write(headerBytes)
            dataOut.writeInt(encryptedPayload.size)
            dataOut.write(encryptedPayload)
            dataOut.writeInt(signature.mlDsaSignature.size)
            dataOut.write(signature.mlDsaSignature)
            dataOut.writeInt(signature.ed25519Signature.size)
            dataOut.write(signature.ed25519Signature)
            dataOut.flush()

            return header
        } finally {
            passphraseKey.close()
            bek.close()
        }
    }

    /**
     * Restores a `.qvault` archive using the current device's Hybrid KEM keypair + backup passphrase.
     */
    fun restoreWithDeviceKey(
        input: InputStream,
        backupPassphrase: CharArray,
        deviceKemKeyPair: HybridKemKeyPair,
        expectedSignerPublicKey: HybridSignPublicKey? = null,
    ): RestoredBackupBundle {
        val parsed = readAndVerifyArchive(input, expectedSignerPublicKey)
        val salt = b64Dec(parsed.header.argon2SaltB64)
        val passphraseKey = kdfEngine.deriveKey(backupPassphrase, salt, parsed.header.argon2Config)
        return try {
            val bek = unwrapBek(parsed.header.deviceSlot, passphraseKey, deviceKemKeyPair, salt, "device")
            decryptParsedArchive(parsed, bek)
        } finally {
            passphraseKey.close()
        }
    }

    /**
     * Restores a `.qvault` archive on a brand-new device using the printed Quantum Recovery Kit (`QV1-...`)
     * and the backup passphrase.
     */
    fun restoreWithRecoveryKit(
        input: InputStream,
        backupPassphrase: CharArray,
        formattedRecoveryKey: String,
    ): RestoredBackupBundle {
        val parsed = readAndVerifyArchive(input, expectedSignerPublicKey = null)
        val salt = b64Dec(parsed.header.argon2SaltB64)
        val passphraseKey = kdfEngine.deriveKey(backupPassphrase, salt, parsed.header.argon2Config)
        val recoverySeed = RecoveryKitCodec.decode(formattedRecoveryKey)
        val recoveryKeyPair = kemEngine.deriveDeterministicKeyPair(recoverySeed)
        return try {
            val bek = unwrapBek(parsed.header.recoverySlot, passphraseKey, recoveryKeyPair, salt, "recovery")
            decryptParsedArchive(parsed, bek)
        } finally {
            recoverySeed.close()
            recoveryKeyPair.close()
            passphraseKey.close()
        }
    }

    private data class ParsedArchive(
        val header: QuantumBackupHeader,
        val headerBytes: ByteArray,
        val encryptedPayload: ByteArray,
    )

    private fun readAndVerifyArchive(
        input: InputStream,
        expectedSignerPublicKey: HybridSignPublicKey?,
    ): ParsedArchive {
        val dataIn = DataInputStream(input)
        val magic = ByteArray(MAGIC.size)
        dataIn.readFully(magic)
        if (!magic.contentEquals(MAGIC)) {
            throw GeneralSecurityException("Not a valid QVault backup archive")
        }

        val headerLen = dataIn.readInt()
        if (headerLen <= 0 || headerLen > 2 * 1024 * 1024) {
            throw GeneralSecurityException("Invalid backup header size: $headerLen")
        }
        val headerBytes = ByteArray(headerLen)
        dataIn.readFully(headerBytes)

        val payloadLen = dataIn.readInt()
        if (payloadLen <= 0 || payloadLen > 512 * 1024 * 1024) {
            throw GeneralSecurityException("Invalid backup payload size: $payloadLen")
        }
        val encryptedPayload = ByteArray(payloadLen)
        dataIn.readFully(encryptedPayload)

        val mlDsaLen = dataIn.readInt()
        if (mlDsaLen <= 0 || mlDsaLen > 16 * 1024) {
            throw GeneralSecurityException("Invalid ML-DSA signature length")
        }
        val mlDsaSig = ByteArray(mlDsaLen)
        dataIn.readFully(mlDsaSig)

        val edLen = dataIn.readInt()
        if (edLen != 64) {
            throw GeneralSecurityException("Invalid Ed25519 signature length")
        }
        val edSig = ByteArray(edLen)
        dataIn.readFully(edSig)

        val header: QuantumBackupHeader
        val embeddedSigner: HybridSignPublicKey
        try {
            header = json.decodeFromString<QuantumBackupHeader>(String(headerBytes, StandardCharsets.UTF_8))
            embeddedSigner = HybridSignPublicKey(
                mlDsaPublicKey = b64Dec(header.signerMlDsaPubB64),
                ed25519PublicKey = b64Dec(header.signerEd25519PubB64),
            )
        } catch (e: Exception) {
            throw GeneralSecurityException("Corrupted or tampered backup header", e)
        }
        if (expectedSignerPublicKey != null && embeddedSigner != expectedSignerPublicKey) {
            throw GeneralSecurityException("Backup signer public key does not match this vault")
        }

        val digestToVerify = HkdfSha3.sha3_512(MAGIC, headerBytes, encryptedPayload)
        val signatureOk = signEngine.verify(
            message = digestToVerify,
            signature = HybridSignature(mlDsaSig, edSig),
            publicKey = embeddedSigner,
            domain = BACKUP_SIGN_DOMAIN,
        )
        if (!signatureOk) {
            throw GeneralSecurityException("Backup integrity check failed: ML-DSA-87 + Ed25519 signature invalid")
        }

        return ParsedArchive(header, headerBytes, encryptedPayload)
    }

    private fun decryptParsedArchive(parsed: ParsedArchive, bek: SecretBytes): RestoredBackupBundle {
        val plainZipOut = ByteArrayOutputStream()
        try {
            AesGcmCipher.decryptStream(
                key = bek,
                input = ByteArrayInputStream(parsed.encryptedPayload),
                output = plainZipOut,
                contextAad = parsed.headerBytes,
            )
            val zipBytes = plainZipOut.toByteArray()
            return try {
                extractPlaintextZip(parsed.header, zipBytes)
            } finally {
                SecretBytes.zeroize(zipBytes)
            }
        } finally {
            bek.close()
        }
    }

    private fun wrapBekForRecipient(
        bek: SecretBytes,
        passphraseKey: SecretBytes,
        recipientPubKey: HybridKemPublicKey,
        salt: ByteArray,
        slotName: String,
    ): BackupKemSlot {
        kemEngine.encapsulate(recipientPubKey, "QVault-Backup-$slotName").use { encap ->
            val slotKek = combinePassphraseAndKem(passphraseKey, encap.sharedSecret, salt, slotName)
            return try {
                val wrapped = bek.useBytes { bekBytes ->
                    AesGcmCipher.encrypt(slotKek, bekBytes, "bek:$slotName".toByteArray(StandardCharsets.UTF_8))
                }
                BackupKemSlot(
                    mlKemCiphertextB64 = b64Enc(encap.ciphertext.mlKemCiphertext),
                    x25519EphemeralPubB64 = b64Enc(encap.ciphertext.x25519EphemeralPub),
                    wrappedBekB64 = b64Enc(wrapped),
                )
            } finally {
                slotKek.close()
            }
        }
    }

    private fun unwrapBek(
        slot: BackupKemSlot,
        passphraseKey: SecretBytes,
        keyPair: HybridKemKeyPair,
        salt: ByteArray,
        slotName: String,
    ): SecretBytes {
        val ciphertext = HybridKemCiphertext(
            mlKemCiphertext = b64Dec(slot.mlKemCiphertextB64),
            x25519EphemeralPub = b64Dec(slot.x25519EphemeralPubB64),
        )
        kemEngine.decapsulate(keyPair.privateKey, keyPair.publicKey, ciphertext, "QVault-Backup-$slotName").use { ss ->
            val slotKek = combinePassphraseAndKem(passphraseKey, ss, salt, slotName)
            return try {
                val bekBytes = AesGcmCipher.decrypt(
                    slotKek,
                    b64Dec(slot.wrappedBekB64),
                    "bek:$slotName".toByteArray(StandardCharsets.UTF_8),
                )
                SecretBytes(bekBytes)
            } finally {
                slotKek.close()
            }
        }
    }

    private fun combinePassphraseAndKem(
        passphraseKey: SecretBytes,
        kemSharedSecret: SecretBytes,
        salt: ByteArray,
        slotName: String,
    ): SecretBytes {
        val combined = ByteArray(passphraseKey.size + kemSharedSecret.size)
        return try {
            passphraseKey.useBytes { p -> System.arraycopy(p, 0, combined, 0, p.size) }
            kemSharedSecret.useBytes { k -> System.arraycopy(k, 0, combined, passphraseKey.size, k.size) }
            SecretBytes(HkdfSha3.derive(combined, salt, "QVault-BackupSlot-$slotName".toByteArray(StandardCharsets.UTF_8), 32))
        } finally {
            SecretBytes.zeroize(combined)
        }
    }

    private fun buildPlaintextZip(
        manifest: BackupVaultManifest,
        documents: List<BackupDocumentPayload>,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            zos.putNextEntry(ZipEntry(MANIFEST_ENTRY))
            zos.write(json.encodeToString(manifest).toByteArray(StandardCharsets.UTF_8))
            zos.closeEntry()

            for (doc in documents) {
                zos.putNextEntry(ZipEntry(doc.record.payloadEntryName))
                zos.write(doc.documentBytes)
                zos.closeEntry()

                if (doc.record.thumbnailEntryName != null && doc.thumbnailBytes != null) {
                    zos.putNextEntry(ZipEntry(doc.record.thumbnailEntryName))
                    zos.write(doc.thumbnailBytes)
                    zos.closeEntry()
                }
            }
        }
        return out.toByteArray()
    }

    private fun extractPlaintextZip(
        header: QuantumBackupHeader,
        zipBytes: ByteArray,
    ): RestoredBackupBundle {
        var manifest: BackupVaultManifest? = null
        val files = mutableMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val safeName = entry.name
                require(!safeName.contains("..") && !safeName.startsWith("/")) {
                    "Unsafe zip entry path: $safeName"
                }
                val bytes = zis.readBytes()
                if (safeName == MANIFEST_ENTRY) {
                    manifest = json.decodeFromString<BackupVaultManifest>(String(bytes, StandardCharsets.UTF_8))
                } else {
                    files[safeName] = bytes
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        val parsedManifest = manifest ?: throw GeneralSecurityException("Backup archive missing manifest")
        return RestoredBackupBundle(header, parsedManifest, files)
    }

    private fun b64Enc(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)
    private fun b64Dec(str: String): ByteArray = Base64.getDecoder().decode(str)

    companion object {
        private val MAGIC = byteArrayOf('Q'.code.toByte(), 'V'.code.toByte(), 'A'.code.toByte(), 'U'.code.toByte(), 'L'.code.toByte(), 'T'.code.toByte(), '1'.code.toByte(), 0)
        private const val BACKUP_SIGN_DOMAIN = "QVault-BackupArchive-Sign-v1"
        private const val MANIFEST_ENTRY = "manifest.json"
    }
}
